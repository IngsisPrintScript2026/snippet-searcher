package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.authentication.AuthenticationService;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * US #10 through snippet-service: only users with access can run, and the engine gets the snippet
 * data.
 */
class InteractiveProxyTest {

    private final SnippetRepo repository = mock(SnippetRepo.class);
    private final UserPermissionService permissions = mock(UserPermissionService.class);
    private final EngineService engineService = mock(EngineService.class);

    private final SnippetService service =
            new SnippetService(
                    repository,
                    mock(AssetService.class),
                    mock(RuleService.class),
                    permissions,
                    mock(TestingService.class),
                    mock(AuthenticationService.class),
                    engineService,
                    mock(SnippetFormattedInterface.class));

    private final Jwt jwt =
            Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .subject("reader")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(60))
                    .build();

    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.1");

    @Test
    void sharedUserCanStartAndEngineReceivesStoredLanguageAndVersion() {
        when(permissions.getUserSnippets("reader", AuthorizationActions.ALL, "token"))
                .thenReturn(List.of());
        when(permissions.getUserSnippets("reader", AuthorizationActions.READ, "token"))
                .thenReturn(List.of(snippet.getId()));
        when(repository.findById(snippet.getId())).thenReturn(Optional.of(snippet));
        when(engineService.startInteractive(any(), eq("token")))
                .thenReturn(ResponseEntity.ok(new StartInteractiveResponse("session-1")));

        ResponseEntity<StartInteractiveResponse> response =
                service.startInteractive(snippet.getId(), jwt, Map.of("K", "v"));

        ArgumentCaptor<StartInteractiveRequest> sent =
                ArgumentCaptor.forClass(StartInteractiveRequest.class);
        verify(engineService).startInteractive(sent.capture(), eq("token"));
        assertEquals("session-1", response.getBody().sessionId());
        assertEquals(SupportedLanguage.PRINTSCRIPT, sent.getValue().language());
        assertEquals("1.1", sent.getValue().version());
        assertEquals(Map.of("K", "v"), sent.getValue().envs());
    }

    @Test
    void userWithoutAccessCanNotRunInteractivelyNorExecute() {
        when(permissions.getUserSnippets(eq("reader"), any(), eq("token"))).thenReturn(List.of());

        assertThrows(
                NoSuchElementException.class,
                () -> service.startInteractive(snippet.getId(), jwt, Map.of()));
        assertThrows(
                NoSuchElementException.class,
                () -> service.execute(snippet.getId(), jwt, List.of(), Map.of()));
        verify(engineService, never()).startInteractive(any(), any());
        verify(engineService, never()).execute(any(), any());
    }
}
