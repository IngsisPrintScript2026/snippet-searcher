package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.authentication.AuthenticationService;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.response.ValidationResult;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.ShareDTO;
import com.ingsis.snippetManager.snippet.dto.testing.GetTestDTO;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormatted;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/** US #1-#7, #10 and #13 over the snippet service, with its collaborators mocked. */
class SnippetServiceFlowsTest {

    private final SnippetRepo repository = mock(SnippetRepo.class);
    private final AssetService assets = mock(AssetService.class);
    private final RuleService rules = mock(RuleService.class);
    private final UserPermissionService permissions = mock(UserPermissionService.class);
    private final TestingService testing = mock(TestingService.class);
    private final AuthenticationService users = mock(AuthenticationService.class);
    private final EngineService engine = mock(EngineService.class);
    private final SnippetFormattedInterface formatted = mock(SnippetFormattedInterface.class);
    private final SnippetService service =
            new SnippetService(
                    repository, assets, rules, permissions, testing, users, engine, formatted);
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
        when(rules.validateSnippet(any(), eq(jwt)))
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

        parser(false);
        assertEquals(
                "line 1, column 2",
                service.createSnippet(fresh, jwt, AuthorizationActions.ALL, "println(;").error());

        when(rules.validateSnippet(any(), eq(jwt)))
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
        verify(testing).runAllTestsForSnippet(id, jwt);

        when(repository.save(any())).thenThrow(new IllegalStateException("db"));
        assertEquals("FAILED", service.updateSnippet(id, jwt, changes, null).status());
        doThrow(new IllegalStateException("redis")).when(rules).lintSnippet(any(), any(Jwt.class));

        assertThrows(
                NoSuchElementException.class,
                () -> service.updateSnippet(UUID.randomUUID(), jwt, changes, "x"));
    }

    @Test
    void downloadsTheOriginalOrTheFormattedVersion() {
        assertArrayEquals("println(1);".getBytes(), service.download(jwt, "original", id));

        UUID slot = UUID.randomUUID();
        when(assets.getSnippet(slot)).thenReturn(ResponseEntity.ok("println( 1 );"));
        // Never formatted: it is formatted now, which creates the mapping.
        when(formatted.findByOriginalSnippetId(id))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new SnippetFormatted(id, slot)));
        assertArrayEquals("println( 1 );".getBytes(), service.download(jwt, "formatted", id));
        verify(rules).formatSnippet(id, jwt);

        assertThrows(RuntimeException.class, () -> service.download(jwt, "otra", id));
        assertThrows(
                RuntimeException.class, () -> service.download(jwt, "original", UUID.randomUUID()));
        when(assets.getSnippet(id)).thenThrow(new IllegalStateException("asset caído"));
        assertThrows(NoSuchElementException.class, () -> service.download(jwt, "original", id));
        when(assets.getSnippet(slot)).thenThrow(new IllegalStateException("asset caído"));
        assertThrows(NoSuchElementException.class, () -> service.download(jwt, "formatted", id));
    }

    @Test
    void deleteRemovesEverythingOrPutsItBack() {
        when(assets.deleteSnippet(id)).thenReturn(ResponseEntity.ok("borrado"));
        assertEquals("borrado", service.deleteSnippet(id, jwt).getBody());

        GetTestDTO test =
                new GetTestDTO(UUID.randomUUID(), id, "t", List.of(), List.of("1"), Map.of(), null);
        when(testing.getTestsBySnippetIds(id, jwt)).thenReturn(List.of(test));
        doThrow(new IllegalStateException("db")).when(repository).delete(snippet);
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR, service.deleteSnippet(id, jwt).getStatusCode());
        verify(testing).createTestSnippets(any(), eq(jwt));

        assertThrows(
                NoSuchElementException.class, () -> service.deleteSnippet(UUID.randomUUID(), jwt));
        assertThrows(
                NoSuchElementException.class,
                () -> service.deleteSnippetUserAuthorization(jwt, UUID.randomUUID()));
    }

    @Test
    void sharesWithExistingUsersOnly() {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(users.userExists("pepe", jwt)).thenReturn(true);
        assertEquals("PASSED", service.shareSnippet(id, jwt, share).status());

        when(users.userExists("pepe", jwt)).thenReturn(false);
        assertThrows(NoSuchElementException.class, () -> service.shareSnippet(id, jwt, share));

        Snippet foreign = new Snippet(UUID.randomUUID(), "f", "", "printscript", "1.0");
        when(repository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThrows(
                SecurityException.class, () -> service.shareSnippet(foreign.getId(), jwt, share));
    }

    @Test
    void doesNotShareTwiceWithTheSameUser() {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(users.userExists("pepe", jwt)).thenReturn(true);
        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.status(HttpStatus.CONFLICT).body("already"))
                .thenReturn(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("down"));

        assertThrows(AlreadySharedException.class, () -> service.shareSnippet(id, jwt, share));
        IllegalStateException down =
                assertThrows(
                        IllegalStateException.class, () -> service.shareSnippet(id, jwt, share));
        assertTrue(down.getMessage().contains("down"));
    }

    @Test
    void readsAndRunsWhatTheUserCanSee() {
        when(permissions.getUserIdBySnippetId(id, "t")).thenReturn("ana");
        when(users.getUserNameById("ana", jwt)).thenReturn("Ana");
        assertEquals("Ana", service.getSnippetById(id, jwt).owner());
        assertThrows(
                NoSuchElementException.class, () -> service.getSnippetById(UUID.randomUUID(), jwt));

        when(engine.execute(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new RunSnippetResponseDTO(List.of("1"), List.of())));
        assertEquals(List.of("1"), service.execute(id, jwt, List.of(), Map.of()).outputs());
        assertThrows(
                NoSuchElementException.class,
                () -> service.execute(UUID.randomUUID(), jwt, List.of(), Map.of()));

        service.startInteractive(id, jwt, null);
        verify(engine).startInteractive(any(), eq("t"));
        service.interactiveEvents("s1", 0, jwt);
        service.interactiveInput("s1", new InteractiveInputRequest("Ana", 0L), jwt);
        verify(engine).interactiveEvents("s1", 0, "t");
    }
}
