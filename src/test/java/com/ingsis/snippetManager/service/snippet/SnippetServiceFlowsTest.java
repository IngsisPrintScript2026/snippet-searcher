package com.ingsis.snippetManager.service.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.AuthenticationClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.rule.ValidationService;
import com.ingsis.snippetManager.service.test.TestRunService;
import com.ingsis.snippetManager.service.test.TestingService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class SnippetServiceFlowsTest {

    private final SnippetRepository repository = mock(SnippetRepository.class);
    private final AssetClient assets = mock(AssetClient.class);
    private final PermissionClient permissions = mock(PermissionClient.class);
    private final TestingService testing = mock(TestingService.class);
    private final AuthenticationClient users = mock(AuthenticationClient.class);
    private final EngineClient engine = mock(EngineClient.class);
    private final SnippetFormattedRepository formatted = mock(SnippetFormattedRepository.class);
    private final ValidationService validation = mock(ValidationService.class);
    private final LintService lint = mock(LintService.class);
    private final FormatService format = mock(FormatService.class);
    private final TestRunService runs = mock(TestRunService.class);
    private final SnippetAccess access = new SnippetAccess(permissions);
    private final SnippetService service =
            new SnippetService(repository, assets, access, validation, lint, runs, format);
    private final SnippetDeletionService deletion =
            new SnippetDeletionService(repository, assets, access, testing);
    private final SnippetDownloadService downloads =
            new SnippetDownloadService(repository, formatted, assets, access, format);
    private final SnippetShareService sharing = new SnippetShareService(repository, access, users);
    private final SnippetListService listService =
            new SnippetListService(
                    repository, new SnippetContent(assets, formatted), access, users);
    private final SnippetExecutionService execution =
            new SnippetExecutionService(repository, access, engine);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
    private final UUID id = snippet.getId();

    @BeforeEach
    void ownedSnippet() {
        when(repository.findById(id)).thenReturn(Optional.of(snippet));
        when(permissions.getUserSnippets("ana", AuthorizationActions.ALL, "t"))
                .thenReturn(List.of(id));
        when(permissions.getUserSnippets("ana", AuthorizationActions.READ, "t"))
                .thenReturn(List.of());
        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.ok("ok"));
        when(assets.getSnippet(any())).thenReturn(ResponseEntity.ok("println(1);"));
        when(permissions.deleteSnippetUserAuthorization(any(), anyString()))
                .thenReturn(ResponseEntity.ok("ok"));
    }

    private void parser(boolean valid) {
        when(validation.validateSnippet(any(), eq(jwt)))
                .thenReturn(new ValidationResult(valid ? null : "line 1, column 2", valid));
    }

    @Test
    void createStoresOnlyValidSnippets() {
        parser(true);
        Snippet fresh = new Snippet(UUID.randomUUID(), "n", "", "printscript", "1.0");
        assertEquals(
                "PENDING",
                service.createSnippet(fresh, jwt, AuthorizationActions.ALL, "println(1);")
                        .status());
        assertEquals("ana", fresh.getOwnerId());
        verify(format).formatInBackground(fresh.getId(), "ana");

        parser(false);
        assertEquals(
                "line 1, column 2",
                service.createSnippet(fresh, jwt, AuthorizationActions.ALL, "println(;").error());

        when(validation.validateSnippet(any(), eq(jwt)))
                .thenThrow(new IllegalStateException("engine caído"));
        assertEquals(
                "FAILED",
                service.createSnippet(fresh, jwt, AuthorizationActions.ALL, "x").status());

        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        assertThrows(
                NoSuchElementException.class,
                () -> service.createSnippet(fresh, jwt, AuthorizationActions.ALL, "x"));
    }

    @Test
    void updateValidatesTheNewContentFirst() {
        Snippet changes = new Snippet("nuevo", "desc", null, null);
        parser(false);
        assertEquals("FAILED", service.updateSnippet(id, jwt, changes, "println(;").status());
        assertEquals("s", snippet.getName());

        parser(true);
        assertEquals("PENDING", service.updateSnippet(id, jwt, changes, "println(2);").status());
        assertEquals("nuevo", snippet.getName());
        verify(runs).runAllTestsForSnippet(id, jwt);
        verify(format).formatInBackground(id, "ana");

        when(repository.save(any())).thenThrow(new IllegalStateException("db"));
        assertEquals("FAILED", service.updateSnippet(id, jwt, changes, null).status());
        doThrow(new IllegalStateException("redis")).when(lint).lintSnippet(any(), any(Jwt.class));
        doThrow(new IllegalStateException("redis")).when(format).formatInBackground(any(), any());
        doReturn(snippet).when(repository).save(any());
        assertEquals("PENDING", service.updateSnippet(id, jwt, changes, "println(3);").status());

        assertThrows(
                NoSuchElementException.class,
                () -> service.updateSnippet(UUID.randomUUID(), jwt, changes, "x"));
    }
}
