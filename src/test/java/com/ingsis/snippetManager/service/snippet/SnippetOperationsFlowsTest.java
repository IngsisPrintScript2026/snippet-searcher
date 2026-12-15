package com.ingsis.snippetManager.service.snippet;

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

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.AuthenticationClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.dto.engine.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.snippet.ShareDTO;
import com.ingsis.snippetManager.dto.test.GetTestDTO;
import com.ingsis.snippetManager.exception.AlreadySharedException;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.rule.ValidationService;
import com.ingsis.snippetManager.service.test.TestRunService;
import com.ingsis.snippetManager.service.test.TestingService;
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

class SnippetOperationsFlowsTest {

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
    void downloadsTheOriginalOrTheFormattedVersion() {
        assertArrayEquals("println(1);".getBytes(), downloads.download(jwt, "original", id));

        UUID slot = UUID.randomUUID();
        when(assets.getSnippet(slot)).thenReturn(ResponseEntity.ok("println( 1 );"));
        when(formatted.findByOriginalSnippetId(id))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new SnippetFormatted(id, slot)));
        assertArrayEquals("println( 1 );".getBytes(), downloads.download(jwt, "formatted", id));
        verify(format).formatSnippet(id, jwt);

        assertThrows(RuntimeException.class, () -> downloads.download(jwt, "otra", id));
        assertThrows(
                RuntimeException.class,
                () -> downloads.download(jwt, "original", UUID.randomUUID()));
        when(assets.getSnippet(id)).thenThrow(new IllegalStateException("asset caído"));
        assertThrows(NoSuchElementException.class, () -> downloads.download(jwt, "original", id));
        when(assets.getSnippet(slot)).thenThrow(new IllegalStateException("asset caído"));
        assertThrows(NoSuchElementException.class, () -> downloads.download(jwt, "formatted", id));
    }

    @Test
    void deleteRemovesEverythingOrPutsItBack() {
        when(assets.deleteSnippet(id)).thenReturn(ResponseEntity.ok("borrado"));
        assertEquals("borrado", deletion.deleteSnippet(id, jwt).getBody());

        GetTestDTO test =
                new GetTestDTO(UUID.randomUUID(), id, "t", List.of(), List.of("1"), Map.of(), null);
        when(testing.getTestsBySnippetIds(id, jwt)).thenReturn(List.of(test));
        doThrow(new IllegalStateException("db")).when(repository).delete(snippet);
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR, deletion.deleteSnippet(id, jwt).getStatusCode());
        verify(testing).createTestSnippets(any(), eq(jwt));

        assertThrows(
                NoSuchElementException.class, () -> deletion.deleteSnippet(UUID.randomUUID(), jwt));
        assertThrows(NoSuchElementException.class, () -> access.revokeAll(jwt, UUID.randomUUID()));
    }

    @Test
    void sharesWithExistingUsersOnly() {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(users.userExists("pepe", jwt)).thenReturn(true);
        assertEquals("PASSED", sharing.shareSnippet(id, jwt, share).status());

        when(users.userExists("pepe", jwt)).thenReturn(false);
        assertThrows(NoSuchElementException.class, () -> sharing.shareSnippet(id, jwt, share));

        Snippet foreign = new Snippet(UUID.randomUUID(), "f", "", "printscript", "1.0");
        when(repository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThrows(
                SecurityException.class, () -> sharing.shareSnippet(foreign.getId(), jwt, share));
    }

    @Test
    void doesNotShareTwiceWithTheSameUser() {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(users.userExists("pepe", jwt)).thenReturn(true);
        when(permissions.createUser(anyString(), any(), any(), anyString()))
                .thenReturn(ResponseEntity.status(HttpStatus.CONFLICT).body("already"))
                .thenReturn(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("down"));

        assertThrows(AlreadySharedException.class, () -> sharing.shareSnippet(id, jwt, share));
        IllegalStateException down =
                assertThrows(
                        IllegalStateException.class, () -> sharing.shareSnippet(id, jwt, share));
        assertTrue(down.getMessage().contains("down"));
    }

    @Test
    void readsAndRunsWhatTheUserCanSee() {
        when(permissions.getUserIdBySnippetId(id, "t")).thenReturn("ana");
        when(users.getUserNameById("ana", jwt)).thenReturn("Ana");
        assertEquals("Ana", listService.getSnippetById(id, jwt).owner());
        assertThrows(
                NoSuchElementException.class,
                () -> listService.getSnippetById(UUID.randomUUID(), jwt));

        when(engine.execute(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new RunSnippetResponseDTO(List.of("1"), List.of())));
        assertEquals(List.of("1"), execution.execute(id, jwt, List.of(), Map.of()).outputs());
        assertThrows(
                NoSuchElementException.class,
                () -> execution.execute(UUID.randomUUID(), jwt, List.of(), Map.of()));

        execution.startInteractive(id, jwt, null);
        verify(engine).startInteractive(any(), eq("t"));
        execution.interactiveEvents("s1", 0, jwt);
        execution.interactiveInput("s1", new InteractiveInputRequest("Ana", 0L), jwt);
        verify(engine).interactiveEvents("s1", 0, "t");
    }
}
