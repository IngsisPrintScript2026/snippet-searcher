package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.AuthenticationClient;
import com.ingsis.snippetManager.dto.snippet.ShareDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.exception.AlreadySharedException;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetShareService {

    private final SnippetRepository repository;
    private final SnippetAccess access;
    private final AuthenticationClient authenticationClient;

    public SnippetShareService(
            SnippetRepository repository,
            SnippetAccess access,
            AuthenticationClient authenticationClient) {
        this.repository = repository;
        this.access = access;
        this.authenticationClient = authenticationClient;
    }

    public SnippetResponseDTO shareSnippet(UUID snippetId, Jwt jwt, ShareDTO shareDTO) {
        Snippet snippet =
                repository
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Snippet not found"));
        if (!access.isOwner(jwt, snippetId)) {
            throw new SecurityException();
        }
        requireUser(shareDTO.userId(), jwt);
        ResponseEntity<String> created =
                access.grant(shareDTO.userId(), shareDTO.action(), snippetId, jwt);
        if (created.getStatusCode() == HttpStatus.CONFLICT) {
            throw new AlreadySharedException();
        }
        if (!created.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("Could not share the snippet: " + created.getBody());
        }
        return SnippetResponses.withStatus(
                SnippetResponses.pending(snippet, SnippetAccess.ownerId(jwt), ""), "PASSED");
    }

    private void requireUser(String userId, Jwt jwt) {
        if (!authenticationClient.userExists(userId, jwt)) {
            throw new NoSuchElementException();
        }
    }
}
