package com.ingsis.snippetManager.service.snippet;

import static com.ingsis.snippetManager.service.snippet.SnippetResponses.failed;
import static com.ingsis.snippetManager.service.snippet.SnippetResponses.pending;
import static com.ingsis.snippetManager.service.snippet.SnippetResponses.validationError;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.rule.ValidationService;
import com.ingsis.snippetManager.service.test.TestRunService;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetService {

    private static final Logger logger = LoggerFactory.getLogger(SnippetService.class);
    private final SnippetRepository repository;
    private final AssetClient assetClient;
    private final SnippetAccess access;
    private final ValidationService validationService;
    private final LintService lintService;
    private final TestRunService testRunService;
    private final FormatService formatService;

    public SnippetService(
            SnippetRepository repository,
            AssetClient assetClient,
            SnippetAccess access,
            ValidationService validationService,
            LintService lintService,
            TestRunService testRunService,
            FormatService formatService) {
        this.repository = repository;
        this.assetClient = assetClient;
        this.access = access;
        this.validationService = validationService;
        this.lintService = lintService;
        this.testRunService = testRunService;
        this.formatService = formatService;
    }

    public SnippetResponseDTO createSnippet(
            Snippet snippet, Jwt jwt, AuthorizationActions actions, String content) {
        String owner = SnippetAccess.ownerId(jwt);
        ResponseEntity<String> user = access.grant(owner, actions, snippet.getId(), jwt);
        if (user == null || !user.getStatusCode().is2xxSuccessful()) {
            throw new NoSuchElementException("Forbidden");
        }
        try {
            return storeIfValid(snippet, jwt, content);
        } catch (Exception e) {
            logger.error("Could not create snippet {}: {}", snippet.getId(), e.getMessage(), e);
            rollbackCreate(jwt, snippet.getId());
            return failed(snippet, owner, content, "Could not create snippet: " + e.getMessage());
        }
    }

    private SnippetResponseDTO storeIfValid(Snippet snippet, Jwt jwt, String content) {
        String owner = SnippetAccess.ownerId(jwt);
        saveSnippetContent(snippet.getId(), content);
        ValidationResult result =
                validationService.validateSnippet(
                        runRequest(snippet.getId(), snippet.getLanguage(), snippet.getVersion()),
                        jwt);
        if (!result.valid()) {
            rollbackCreate(jwt, snippet.getId());
            return failed(snippet, owner, content, validationError(result));
        }
        snippet.setOwnerId(owner);
        repository.save(snippet);
        enqueueLint(snippet, jwt);
        enqueueFormat(snippet.getId(), owner);
        return pending(snippet, owner, content);
    }

    private static SimpleRunSnippet runRequest(UUID id, String language, String version) {
        return new SimpleRunSnippet(id, SupportedLanguage.valueOf(language.toUpperCase()), version);
    }

    public SnippetResponseDTO updateSnippet(UUID id, Jwt jwt, Snippet changes, String content) {
        if (!access.isOwner(jwt, id)) {
            throw new NoSuchElementException("Forbidden");
        }
        Snippet snippet =
                repository
                        .findById(id)
                        .orElseThrow(() -> new NoSuchElementException("Snippet not found"));
        String language = valueOr(changes.getLanguage(), snippet.getLanguage());
        String version = valueOr(changes.getVersion(), snippet.getVersion());
        ValidationResult result =
                validateCandidate(
                        content == null ? "" : content, runRequest(null, language, version), jwt);
        if (!result.valid()) {
            return failed(snippet, SnippetAccess.ownerId(jwt), content, validationError(result));
        }
        applyChanges(snippet, changes, language, version);
        return saveUpdate(snippet, jwt, content);
    }

    private static void applyChanges(
            Snippet snippet, Snippet changes, String language, String version) {
        snippet.setName(valueOr(changes.getName(), snippet.getName()));
        snippet.setDescription(changes.getDescription());
        snippet.setLanguage(language);
        snippet.setVersion(version);
    }

    private ValidationResult validateCandidate(String content, SimpleRunSnippet target, Jwt jwt) {
        UUID candidate = UUID.randomUUID();
        try {
            assetClient.saveSnippet(candidate, content);
            return validationService.validateSnippet(
                    new SimpleRunSnippet(candidate, target.language(), target.version()), jwt);
        } finally {
            deleteQuietly(candidate);
        }
    }

    private SnippetResponseDTO saveUpdate(Snippet snippet, Jwt jwt, String content) {
        String userId = SnippetAccess.ownerId(jwt);
        try {
            assetClient.saveSnippet(snippet.getId(), content == null ? "" : content);
            repository.save(snippet);
        } catch (Exception e) {
            logger.error("Could not update snippet {}: {}", snippet.getId(), e.getMessage(), e);
            return failed(snippet, userId, content, "Could not update snippet: " + e.getMessage());
        }
        enqueueLint(snippet, jwt);
        testRunService.runAllTestsForSnippet(snippet.getId(), jwt);
        enqueueFormat(snippet.getId(), userId);
        return pending(snippet, userId, content);
    }

    private static String valueOr(String value, String fallback) {
        return value != null ? value : fallback;
    }

    private void rollbackCreate(Jwt jwt, UUID snippetId) {
        try {
            access.revokeAll(jwt, snippetId);
        } catch (RuntimeException e) {
            logger.warn(
                    "Could not remove permissions of rejected snippet {}: {}",
                    snippetId,
                    e.getMessage());
        }
        deleteQuietly(snippetId);
    }

    private void deleteQuietly(UUID assetId) {
        try {
            assetClient.deleteSnippet(assetId);
        } catch (RuntimeException e) {
            logger.warn("Could not delete temporary asset {}: {}", assetId, e.getMessage());
        }
    }

    private void enqueueLint(Snippet snippet, Jwt jwt) {
        try {
            lintService.lintSnippet(snippet, jwt);
        } catch (RuntimeException e) {
            logger.warn(
                    "Could not enqueue lint for snippet {}: {}", snippet.getId(), e.getMessage());
        }
    }

    private void enqueueFormat(UUID snippetId, String ownerId) {
        try {
            formatService.formatInBackground(snippetId, ownerId);
        } catch (RuntimeException e) {
            logger.warn("Could not enqueue format for snippet {}: {}", snippetId, e.getMessage());
        }
    }

    public ResponseEntity<String> saveSnippetContent(UUID snippetId, String content) {
        return assetClient.saveSnippet(snippetId, content == null ? "" : content);
    }
}
