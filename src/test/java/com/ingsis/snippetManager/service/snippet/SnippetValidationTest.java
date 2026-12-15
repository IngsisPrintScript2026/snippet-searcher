package com.ingsis.snippetManager.service.snippet;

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

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.AuthenticationClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.snippet.SnippetDetailDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.rule.ValidationService;
import com.ingsis.snippetManager.service.test.TestRunService;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class SnippetValidationTest {

    private static final String PARSER_ERROR =
            "Type mismatch: expected number but got string at line 1, column 17";

    private final SnippetRepository repository = mock(SnippetRepository.class);
    private final AssetClient assetClient = mock(AssetClient.class);
    private final ValidationService ruleService = mock(ValidationService.class);
    private final LintService lint = mock(LintService.class);
    private final PermissionClient permissions = mock(PermissionClient.class);
    private final TestRunService testingService = mock(TestRunService.class);
    private final AuthenticationClient authentication = mock(AuthenticationClient.class);

    private final SnippetAccess access = new SnippetAccess(permissions);
    private final SnippetService service =
            new SnippetService(
                    repository,
                    assetClient,
                    access,
                    ruleService,
                    lint,
                    testingService,
                    mock(FormatService.class));
    private final SnippetListService listService =
            new SnippetListService(
                    repository,
                    new SnippetContent(assetClient, mock(SnippetFormattedRepository.class)),
                    access,
                    authentication);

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
        verify(assetClient).deleteSnippet(snippet.getId());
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
        verify(lint).lintSnippet(snippet, jwt);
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
        verify(assetClient).deleteSnippet(validated.getValue().snippetId());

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
        when(assetClient.getSnippet(stored.getId()))
                .thenReturn(ResponseEntity.ok("let my_var: number = 1;"));

        SnippetDetailDTO detail = listService.getSnippetById(stored.getId(), jwt);

        assertEquals(SnippetStatus.FAILED, detail.lintStatus());
        assertEquals(
                List.of("Identifier 'my_var' must be camel case at line 1, column 5"),
                detail.lintViolations());
    }
}
