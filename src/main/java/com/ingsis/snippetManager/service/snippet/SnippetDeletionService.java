package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.dto.test.GetTestDTO;
import com.ingsis.snippetManager.dto.test.TestDTO;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.test.TestingService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetDeletionService {

    private final SnippetRepository repository;
    private final AssetClient assetClient;
    private final SnippetAccess access;
    private final TestingService testingService;

    public SnippetDeletionService(
            SnippetRepository repository,
            AssetClient assetClient,
            SnippetAccess access,
            TestingService testingService) {
        this.repository = repository;
        this.assetClient = assetClient;
        this.access = access;
        this.testingService = testingService;
    }

    public ResponseEntity<String> deleteSnippet(UUID snippetId, Jwt jwt) {
        if (!access.isOwner(jwt, snippetId)) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        Snippet snippet =
                repository
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Snippet not found"));
        List<GetTestDTO> tests = testingService.getTestsBySnippetIds(snippetId, jwt);
        try {
            access.revokeAll(jwt, snippetId);
            testingService.deleteTestsBySnippet(snippetId);
            repository.delete(snippet);
            return assetClient.deleteSnippet(snippetId);
        } catch (Exception e) {
            restore(snippet, jwt, tests);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to delete snippet content");
        }
    }

    private void restore(Snippet snippet, Jwt jwt, List<GetTestDTO> tests) {
        UUID snippetId = snippet.getId();
        access.grant(SnippetAccess.ownerId(jwt), AuthorizationActions.ALL, snippetId, jwt);
        for (GetTestDTO test : tests == null ? List.<GetTestDTO>of() : tests) {
            testingService.createTestSnippets(
                    new TestDTO(snippetId, test.name(), test.inputs(), test.outputs(), test.envs()),
                    jwt);
        }
        repository.save(snippet);
        assetClient.saveSnippet(snippetId, assetClient.getSnippet(snippetId).getBody());
    }
}
