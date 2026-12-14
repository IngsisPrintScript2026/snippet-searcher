package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveEventsResponse;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.dto.engine.request.RunSnippetRequestDTO;
import com.ingsis.snippetManager.dto.engine.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetExecutionService {

    private final SnippetRepository repository;
    private final SnippetAccess access;
    private final EngineClient engineClient;

    public SnippetExecutionService(
            SnippetRepository repository, SnippetAccess access, EngineClient engineClient) {
        this.repository = repository;
        this.access = access;
        this.engineClient = engineClient;
    }

    public RunSnippetResponseDTO execute(
            UUID snippetId, Jwt jwt, List<String> inputs, Map<String, String> envs) {
        Snippet snippet = readable(snippetId, jwt);
        return engineClient
                .execute(
                        new RunSnippetRequestDTO(
                                snippetId, languageOf(snippet), inputs, snippet.getVersion(), envs),
                        jwt.getTokenValue())
                .getBody();
    }

    public ResponseEntity<StartInteractiveResponse> startInteractive(
            UUID snippetId, Jwt jwt, Map<String, String> envs) {
        Snippet snippet = readable(snippetId, jwt);
        return engineClient.startInteractive(
                new StartInteractiveRequest(
                        snippetId,
                        languageOf(snippet),
                        snippet.getVersion(),
                        envs == null ? Map.of() : envs),
                jwt.getTokenValue());
    }

    public ResponseEntity<InteractiveEventsResponse> interactiveEvents(
            String sessionId, long from, Jwt jwt) {
        return engineClient.interactiveEvents(sessionId, from, jwt.getTokenValue());
    }

    public ResponseEntity<Void> interactiveInput(
            String sessionId, InteractiveInputRequest input, Jwt jwt) {
        return engineClient.interactiveInput(sessionId, input, jwt.getTokenValue());
    }

    private Snippet readable(UUID snippetId, Jwt jwt) {
        if (!access.canRead(jwt, snippetId)) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        return repository
                .findById(snippetId)
                .orElseThrow(() -> new NoSuchElementException("Snippet not found"));
    }

    private static SupportedLanguage languageOf(Snippet snippet) {
        return SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase());
    }
}
