package com.ingsis.snippetManager.service.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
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

class InteractiveProxyTest {

    private final SnippetRepository repository = mock(SnippetRepository.class);
    private final PermissionClient permissions = mock(PermissionClient.class);
    private final EngineClient engineClient = mock(EngineClient.class);

    private final SnippetExecutionService service =
            new SnippetExecutionService(repository, new SnippetAccess(permissions), engineClient);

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
        when(engineClient.startInteractive(any(), eq("token")))
                .thenReturn(ResponseEntity.ok(new StartInteractiveResponse("session-1")));

        ResponseEntity<StartInteractiveResponse> response =
                service.startInteractive(snippet.getId(), jwt, Map.of("K", "v"));

        ArgumentCaptor<StartInteractiveRequest> sent =
                ArgumentCaptor.forClass(StartInteractiveRequest.class);
        verify(engineClient).startInteractive(sent.capture(), eq("token"));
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
        verify(engineClient, never()).startInteractive(any(), any());
        verify(engineClient, never()).execute(any(), any());
    }
}
