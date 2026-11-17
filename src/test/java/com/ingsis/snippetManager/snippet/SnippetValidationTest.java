package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.authentication.AuthenticationService;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.request.SimpleRunSnippet;
import com.ingsis.snippetManager.intermediate.engine.dto.response.ValidationResult;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.dto.SnippetDetailDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.SnippetResponseDTO;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/** US #1-#4 (parser errors reach the user) and US #6 (lint violations in the detail). */
class SnippetValidationTest {

    private static final String PARSER_ERROR =
            "Type mismatch: expected number but got string at line 1, column 17";

    private final SnippetRepo repository = mock(SnippetRepo.class);
    private final AssetService assetService = mock(AssetService.class);
    private final RuleService ruleService = mock(RuleService.class);
    private final UserPermissionService permissions = mock(UserPermissionService.class);
    private final TestingService testingService = mock(TestingService.class);
    private final AuthenticationService authentication = mock(AuthenticationService.class);

    private final SnippetService service =
            new SnippetService(
                    repository,
                    assetService,
                    ruleService,
                    permissions,
                    testingService,
                    authentication,
                    mock(EngineService.class),
                    mock(SnippetFormattedInterface.class));

    private final Jwt jwt =
            Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .subject("user-1")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(60))
                    .build();

    @Test
    void createRejectsInvalidSnippetWithParserErrorAndDoesNotSaveIt() {
        Snippet snippet = new Snippet(UUID.randomUUID(), "bad", "", "printscript", "1.0");
        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.ok("ok"));
        when(ruleService.validateSnippet(any(), any()))
                .thenReturn(new ValidationResult(PARSER_ERROR, false));

        SnippetResponseDTO response =
                service.createSnippet(
                        snippet, jwt, AuthorizationActions.ALL, "let a: number = \"x\";");

        assertEquals("FAILED", response.status());
        assertEquals(PARSER_ERROR, response.error());
        verify(repository, never()).save(any());
        verify(assetService).deleteSnippet(snippet.getId());
    }

    @Test
    void createValidSnippetEnqueuesLint() {
        Snippet snippet = new Snippet(UUID.randomUUID(), "ok", "", "printscript", "1.0");
        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.ok("ok"));
        when(ruleService.validateSnippet(any(), any()))
                .thenReturn(new ValidationResult(null, true));

        SnippetResponseDTO response =
                service.createSnippet(snippet, jwt, AuthorizationActions.ALL, "println(1);");

        assertEquals("PENDING", response.status());
        assertNull(response.error());
        verify(repository).save(snippet);
        verify(ruleService).lintSnippet(snippet, jwt);
    }

    @Test
    void updateValidatesWithTheNewVersionAndKeepsSnippetWhenInvalid() {
        Snippet stored = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
        when(permissions.getUserSnippets("user-1", AuthorizationActions.ALL, "token"))
                .thenReturn(List.of(stored.getId()));
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(ruleService.validateSnippet(any(), any()))
                .thenReturn(new ValidationResult(PARSER_ERROR, false));

        SnippetResponseDTO response =
                service.updateSnippet(
                        stored.getId(),
                        jwt,
                        new Snippet("s", "", "printscript", "1.1"),
                        "const x: boolean = 1;");

        ArgumentCaptor<SimpleRunSnippet> validated =
                ArgumentCaptor.forClass(SimpleRunSnippet.class);
        verify(ruleService).validateSnippet(validated.capture(), eq(jwt));
        assertEquals("1.1", validated.getValue().version());
        assertEquals(SupportedLanguage.PRINTSCRIPT, validated.getValue().language());
        // the temporary copy used for validation is always removed
        verify(assetService).deleteSnippet(validated.getValue().snippetId());

        assertEquals("FAILED", response.status());
        assertEquals(PARSER_ERROR, response.error());
        assertEquals("1.0", stored.getVersion());
        verify(repository, never()).save(any());
        verify(testingService, never()).runAllTestsForSnippet(any(), any(Jwt.class));
    }

    @Test
    void updateWithoutOwnershipIsForbidden() {
        when(permissions.getUserSnippets("user-1", AuthorizationActions.ALL, "token"))
                .thenReturn(List.of());

        assertThrows(
                NoSuchElementException.class,
                () ->
                        service.updateSnippet(
                                UUID.randomUUID(),
                                jwt,
                                new Snippet("s", "", "printscript", "1.0"),
                                "println(1);"));
    }

    @Test
    void detailIncludesLastLintResultAndViolations() {
        Snippet stored = new Snippet(UUID.randomUUID(), "s", "desc", "printscript", "1.0");
        stored.setLintStatus(SnippetStatus.FAILED);
        stored.setLintViolations(
                List.of("Identifier 'my_var' must be camel case at line 1, column 5"));
        when(permissions.getUserSnippets("user-1", AuthorizationActions.ALL, "token"))
                .thenReturn(List.of(stored.getId()));
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(assetService.getSnippet(stored.getId()))
                .thenReturn(ResponseEntity.ok("let my_var: number = 1;"));

        SnippetDetailDTO detail = service.getSnippetById(stored.getId(), jwt);

        assertEquals(SnippetStatus.FAILED, detail.lintStatus());
        assertEquals(
                List.of("Identifier 'my_var' must be camel case at line 1, column 5"),
                detail.lintViolations());
    }
}
