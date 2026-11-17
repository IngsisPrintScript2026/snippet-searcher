package com.ingsis.snippetManager.snippet;

import com.ingsis.snippetManager.authentication.AuthenticationService;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveEventsResponse;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.intermediate.engine.dto.request.RunSnippetRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.SimpleRunSnippet;
import com.ingsis.snippetManager.intermediate.engine.dto.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.response.ValidationResult;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.dto.PaginatedSnippets;
import com.ingsis.snippetManager.snippet.dto.SnippetDetailDTO;
import com.ingsis.snippetManager.snippet.dto.SnippetListItemDTO;
import com.ingsis.snippetManager.snippet.dto.filters.Order;
import com.ingsis.snippetManager.snippet.dto.filters.Property;
import com.ingsis.snippetManager.snippet.dto.filters.SortBy;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.ShareDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.SnippetFilterDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.SnippetResponseDTO;
import com.ingsis.snippetManager.snippet.dto.testing.GetTestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestDTO;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormatted;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SnippetService {

    private final SnippetRepo repository;
    private final RuleService ruleService;
    private final AssetService assetService;
    private final UserPermissionService userPermissionService;
    private final TestingService testingService;
    private final AuthenticationService authenticationService;
    private final EngineService engineService;
    private final SnippetFormattedInterface snippetFormattedInterface;
    private static final Logger logger = LoggerFactory.getLogger(SnippetService.class);

    public SnippetService(SnippetRepo repository, AssetService assetService, RuleService ruleService,
            UserPermissionService userPermissionService, TestingService testingService,
            AuthenticationService authenticationService, EngineService engineService,
            SnippetFormattedInterface snippetFormattedInterface) {
        this.repository = repository;
        this.assetService = assetService;
        this.ruleService = ruleService;
        this.userPermissionService = userPermissionService;
        this.testingService = testingService;
        this.authenticationService = authenticationService;
        this.engineService = engineService;
        this.snippetFormattedInterface = snippetFormattedInterface;
    }

    private String getToken(Jwt token) {
        return token.getTokenValue();
    }

    private static String getOwnerId(Jwt jwt) {
        return jwt.getClaimAsString("sub");
    }

    private ResponseEntity<String> createUser(Snippet snippet, Jwt jwt, AuthorizationActions actions) {
        return userPermissionService.createUser(getOwnerId(jwt), actions, snippet.getId(), getToken(jwt));
    }

    private @NotNull List<UUID> getAllUuids(String subject, Property principal, String token) {
        if (principal == Property.BOTH || principal == null) {
            Set<UUID> set = Stream
                    .concat(userPermissionService.getUserSnippets(subject, AuthorizationActions.ALL, token).stream(),
                            userPermissionService.getUserSnippets(subject, AuthorizationActions.READ, token).stream())
                    .collect(Collectors.toSet());
            return List.copyOf(set);
        }
        // se sustituye por un switch de permisos
        AuthorizationActions authorizationActions = principal == Property.OWNER
                ? AuthorizationActions.ALL
                : AuthorizationActions.READ;
        logger.info("getAllUuids {}", authorizationActions);
        return userPermissionService.getUserSnippets(subject, authorizationActions, token);
    }

    /**
     * US #1/#3: the snippet is only stored if the parser accepts it. Otherwise the
     * response is FAILED and {@code error} carries the violated rule with its line
     * and column, as the engine reports it.
     */
    public SnippetResponseDTO createSnippet(Snippet snippet, Jwt jwt, AuthorizationActions actions, String content) {
        ResponseEntity<String> user = createUser(snippet, jwt, actions);
        if (user == null || !user.getStatusCode().is2xxSuccessful()) {
            throw new NoSuchElementException("Forbidden");
        }
        try {
            saveSnippetContent(snippet.getId(), content);
            ValidationResult result = ruleService.validateSnippet(new SimpleRunSnippet(snippet.getId(),
                    SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()), snippet.getVersion()), jwt);

            if (!result.valid()) {
                rollbackCreate(jwt, snippet.getId());
                return response(snippet, getOwnerId(jwt), content, FAILED, validationError(result));
            }
            snippet.setOwnerId(getOwnerId(jwt));
            repository.save(snippet);
            enqueueLint(snippet, jwt);
            return response(snippet, getOwnerId(jwt), content, PENDING, null);
        } catch (Exception e) {
            logger.error("Could not create snippet {}: {}", snippet.getId(), e.getMessage(), e);
            rollbackCreate(jwt, snippet.getId());
            return response(snippet, getOwnerId(jwt), content, FAILED, "Could not create snippet: " + e.getMessage());
        }
    }

    /**
     * US #2/#4: the new content is validated against the language and version sent
     * in the update (not the stored ones). An invalid update leaves the snippet
     * untouched and returns the parser error.
     */
    public SnippetResponseDTO updateSnippet(UUID id, Jwt jwt, Snippet updatedSnippet, String content) {
        String userId = getOwnerId(jwt);
        if (!validateSnippet(userId, id, AuthorizationActions.ALL, getToken(jwt))) {
            throw new NoSuchElementException("Forbidden");
        }
        Snippet snippet = repository.findById(id).orElseThrow(() -> new NoSuchElementException("Snippet not found"));
        String language = updatedSnippet.getLanguage() != null ? updatedSnippet.getLanguage() : snippet.getLanguage();
        String version = updatedSnippet.getVersion() != null ? updatedSnippet.getVersion() : snippet.getVersion();
        String newContent = content == null ? "" : content;

        UUID candidate = UUID.randomUUID();
        ValidationResult result;
        try {
            assetService.saveSnippet(candidate, newContent);
            result = ruleService.validateSnippet(
                    new SimpleRunSnippet(candidate, SupportedLanguage.valueOf(language.toUpperCase()), version), jwt);
        } finally {
            deleteQuietly(candidate);
        }
        if (!result.valid()) {
            return response(snippet, userId, content, FAILED, validationError(result));
        }

        snippet.setName(updatedSnippet.getName() != null ? updatedSnippet.getName() : snippet.getName());
        snippet.setDescription(updatedSnippet.getDescription());
        snippet.setLanguage(language);
        snippet.setVersion(version);
        try {
            assetService.saveSnippet(snippet.getId(), newContent);
            repository.save(snippet);
        } catch (Exception e) {
            logger.error("Could not update snippet {}: {}", id, e.getMessage(), e);
            return response(snippet, userId, content, FAILED, "Could not update snippet: " + e.getMessage());
        }
        enqueueLint(snippet, jwt);
        testingService.runAllTestsForSnippet(snippet.getId(), jwt);
        return response(snippet, userId, content, PENDING, null);
    }

    private static final String FAILED = "FAILED";
    private static final String PENDING = "PENDING";

    private static SnippetResponseDTO response(Snippet snippet, String user, String content, String status,
            String error) {
        return new SnippetResponseDTO(snippet.getId(), snippet.getName(), snippet.getLanguage(), snippet.getVersion(),
                user, content, status, error);
    }

    private static String validationError(ValidationResult result) {
        return result.message() != null && !result.message().isBlank() ? result.message() : "Invalid snippet";
    }

    /**
     * Undoes a rejected create (permission + content) without hiding the original
     * error.
     */
    private void rollbackCreate(Jwt jwt, UUID snippetId) {
        try {
            deleteSnippetUserAuthorization(jwt, snippetId);
        } catch (RuntimeException e) {
            logger.warn("Could not remove permissions of rejected snippet {}: {}", snippetId, e.getMessage());
        }
        deleteQuietly(snippetId);
    }

    private void deleteQuietly(UUID assetId) {
        try {
            assetService.deleteSnippet(assetId);
        } catch (RuntimeException e) {
            logger.warn("Could not delete temporary asset {}: {}", assetId, e.getMessage());
        }
    }

    /**
     * New or edited content must be linted for the list to show its real validity.
     * A Redis failure must not undo a create/update that already succeeded: the
     * snippet stays PENDING and is relinted on the next rule change.
     */
    private void enqueueLint(Snippet snippet, Jwt jwt) {
        try {
            ruleService.lintSnippet(snippet, jwt);
        } catch (RuntimeException e) {
            logger.warn("Could not enqueue lint for snippet {}: {}", snippet.getId(), e.getMessage());
        }
    }

    /**
     * US #5: snippets the user can access (author, shared with them, or both),
     * filterable by name, language and validity, and sortable by any of those
     * fields. Validity is the stored lint result (lintStatus), updated
     * asynchronously by LintResultConsumer: listing never calls the engine.
     */
    public PaginatedSnippets getFilteredSnippets(SnippetFilterDTO filterDTO, int page, int pageSize, Jwt jwt) {
        SnippetFilterDTO filter = filterDTO != null
                ? filterDTO
                : new SnippetFilterDTO(null, null, null, null, null, Property.BOTH);
        SnippetStatus compliance = parseCompliance(filter.compliance());

        List<UUID> uuids = getAllUuids(getOwnerId(jwt), filter.property(), getToken(jwt));
        Stream<Snippet> stream = repository.findAllById(uuids).stream();

        if (filter.name() != null && !filter.name().isBlank()) {
            String nameFilter = filter.name().toLowerCase();
            stream = stream.filter(s -> s.getName() != null && s.getName().toLowerCase().contains(nameFilter));
        }
        if (filter.language() != null && !filter.language().isBlank()) {
            stream = stream.filter(s -> filter.language().equalsIgnoreCase(s.getLanguage()));
        }
        if (compliance != null) {
            stream = stream.filter(s -> lintStatusOf(s) == compliance);
        }

        List<Snippet> filtered = stream.sorted(comparatorFor(filter.sortBy(), filter.order())).toList();

        int total = filtered.size();
        int safePageSize = Math.max(1, pageSize);
        int from = Math.max(0, page) * safePageSize;
        int to = Math.min(from + safePageSize, total);
        List<Snippet> pageItems = from < total ? filtered.subList(from, to) : List.of();

        // Author and content mean one HTTP call each: only for the requested page.
        List<SnippetListItemDTO> items = pageItems.stream()
                .map(s -> new SnippetListItemDTO(s.getId(), s.getName(), s.getLanguage(), s.getVersion(),
                        findUserBySnippetId(s.getId(), jwt), lintStatusOf(s),
                        assetService.getSnippet(s.getId()).getBody()))
                .toList();

        return new PaginatedSnippets(page, safePageSize, total, items);
    }

    private static SnippetStatus lintStatusOf(Snippet snippet) {
        return snippet.getLintStatus() == null ? SnippetStatus.PENDING : snippet.getLintStatus();
    }

    /** Accepts the backend status names and the valid/invalid aliases. */
    static SnippetStatus parseCompliance(String compliance) {
        if (compliance == null || compliance.isBlank()) {
            return null;
        }
        return switch (compliance.trim().toUpperCase()) {
            case "PASSED", "VALID", "COMPILE" -> SnippetStatus.PASSED;
            case "FAILED", "INVALID", "NOT COMPILE", "NOT_COMPILE" -> SnippetStatus.FAILED;
            case "PENDING" -> SnippetStatus.PENDING;
            case "TO_DO" -> SnippetStatus.TO_DO;
            default ->
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid compliance filter: " + compliance);
        };
    }

    static Comparator<Snippet> comparatorFor(SortBy sortBy, Order order) {
        Comparator<String> text = Comparator.nullsLast(String::compareToIgnoreCase);
        Comparator<Snippet> comparator = switch (sortBy == null ? SortBy.NAME : sortBy) {
            case NAME -> Comparator.comparing(Snippet::getName, text);
            case LANGUAGE -> Comparator.comparing(Snippet::getLanguage, text);
            case COMPLIANCE -> Comparator.comparing(SnippetService::lintStatusOf);
        };
        if (order == Order.DESC) {
            comparator = comparator.reversed();
        }
        // Tie-break always by ascending name, so the order is stable between pages.
        return comparator.thenComparing(Snippet::getName, text);
    }
    public String downloadSnippetContent(UUID snippetId) {
        try {
            ResponseEntity<String> response = assetService.getSnippet(repository.findById(snippetId)
                    .orElseThrow(() -> new RuntimeException("Snippet not found")).getId());
            logger.info("{}", snippetId);
            return response.getBody() != null ? response.getBody() : "";
        } catch (Exception e) {
            logger.error("Error downloading snippet content for {}: {}", snippetId, e.getMessage(), e);
            throw new NoSuchElementException(e);
        }
    }

    public String downloadFormattedSnippetContent(UUID snippetId) {
        try {
            SnippetFormatted mapping = snippetFormattedInterface.findByOriginalSnippetId(snippetId)
                    .orElseThrow(() -> new NoSuchElementException("Not formatted yet"));

            UUID formatId = mapping.getFormattedSnippetId();

            ResponseEntity<String> response = assetService.getSnippet(formatId);

            return response.getBody() != null ? response.getBody() : "";

        } catch (Exception e) {
            logger.error("Error downloading formatted snippet for {}: {}", snippetId, e.getMessage(), e);
            throw new NoSuchElementException(e);
        }
    }

    public byte[] download(Jwt jwt, String version, UUID snippetId) {
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))
                && !validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.READ, getToken(jwt))) {
            throw new RuntimeException("Snippet validation failed");
        }
        String content;
        if ("original".equals(version)) {
            content = downloadSnippetContent(snippetId);
        } else if ("formatted".equals(version)) {
            if (snippetFormattedInterface.findByOriginalSnippetId(snippetId).isEmpty()) {
                // Never formatted yet: format it now with the owner's rules.
                ruleService.formatSnippet(snippetId, jwt);
            }
            content = downloadFormattedSnippetContent(snippetId);
        } else {
            throw new RuntimeException("Unsupported version");
        }
        return content.getBytes(StandardCharsets.UTF_8);
    }

    public ResponseEntity<String> deleteSnippet(UUID snippetId, Jwt jwt) {
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        Snippet snippet = repository.findById(snippetId).orElseThrow(() -> new RuntimeException("Snippet not found"));
        List<GetTestDTO> test = testingService.getTestsBySnippetIds(snippetId, jwt);
        try {
            deleteSnippetUserAuthorization(jwt, snippetId);
            deleteTest(jwt, snippetId);
            repository.delete(snippet);
            return assetService.deleteSnippet(snippetId);
        } catch (Exception e) {
            createUser(snippet, jwt, AuthorizationActions.ALL);
            List<GetTestDTO> list = test == null ? List.of() : test;
            for (GetTestDTO getTestDTO : list) {
                testingService.createTestSnippets(new TestDTO(snippetId, getTestDTO.name(), getTestDTO.inputs(),
                        getTestDTO.outputs(), getTestDTO.envs()), jwt);
            }
            repository.save(snippet);
            assetService.saveSnippet(snippetId, assetService.getSnippet(snippetId).getBody());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to delete snippet content");
        }
    }

    public boolean validateSnippet(String subject, UUID snippetId, AuthorizationActions authorizationActions,
            String token) {
        return userPermissionService.getUserSnippets(subject, authorizationActions, token).contains(snippetId);
    }

    public String deleteSnippetUserAuthorization(Jwt jwt, UUID snippetId) {
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        return userPermissionService.deleteSnippetUserAuthorization(snippetId, getToken(jwt)).getBody();
    }

    public ResponseEntity<String> deleteTest(Jwt jwt, UUID snippetId) {
        return ResponseEntity.ok(testingService.deleteTestsBySnippet(snippetId));
    }

    public SnippetDetailDTO getSnippetById(UUID id, Jwt jwt) {
        if (!validateSnippet(getOwnerId(jwt), id, AuthorizationActions.ALL, getToken(jwt))
                && !validateSnippet(getOwnerId(jwt), id, AuthorizationActions.READ, getToken(jwt))) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        Snippet snippet = repository.findById(id).orElseThrow(() -> new RuntimeException("Snippet not found"));
        String content = assetService.getSnippet(snippet.getId()).getBody();
        return new SnippetDetailDTO(snippet.getId(), snippet.getName(), snippet.getDescription(), snippet.getLanguage(),
                snippet.getVersion(), findUserBySnippetId(snippet.getId(), jwt), content, lintStatusOf(snippet),
                snippet.getLintViolations());
    }

    public ResponseEntity<String> saveSnippetContent(UUID snippetId, String content) {
        return assetService.saveSnippet(snippetId, content == null ? "" : content);
    }

    public SnippetResponseDTO shareSnippet(UUID snippetId, Jwt jwt, ShareDTO shareDTO) {
        Snippet snippet = repository.findById(snippetId).orElseThrow(() -> new RuntimeException("Snippet not found"));
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))) {
            throw new SecurityException();
        }
        if (!authenticationService.userExists(shareDTO.userId(), jwt)) {
            throw new NoSuchElementException();
        }
        userPermissionService.createUser(shareDTO.userId(), shareDTO.action(), snippetId, getToken(jwt));
        return new SnippetResponseDTO(snippet.getId(), snippet.getName(), snippet.getLanguage(), snippet.getVersion(),
                getOwnerId(jwt), "", "PASSED", null);
    }

    public String findUserBySnippetId(UUID snippetId, Jwt jwt) {
        String userId = userPermissionService.getUserIdBySnippetId(snippetId, jwt.getTokenValue());
        return authenticationService.getUserNameById(userId, jwt);
    }

    public RunSnippetResponseDTO execute(UUID snippetId, Jwt jwt, List<String> inputs, Map<String, String> envs) {
        requireReadAccess(snippetId, jwt);
        Snippet snippet = repository.findById(snippetId).orElseThrow(() -> new RuntimeException("Snippet not found"));
        return engineService.execute(new RunSnippetRequestDTO(snippetId,
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()), inputs, snippet.getVersion(), envs),
                getToken(jwt)).getBody();
    }

    // ---- Interactive execution (US #10): the engine runs it, this service checks
    // access ----

    public ResponseEntity<StartInteractiveResponse> startInteractive(UUID snippetId, Jwt jwt,
            Map<String, String> envs) {
        requireReadAccess(snippetId, jwt);
        Snippet snippet = repository.findById(snippetId)
                .orElseThrow(() -> new NoSuchElementException("Snippet not found"));
        return engineService.startInteractive(
                new StartInteractiveRequest(snippetId, SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()),
                        snippet.getVersion(), envs == null ? Map.of() : envs),
                getToken(jwt));
    }

    /**
     * The engine only returns sessions of the JWT's user, so no extra check is
     * needed here.
     */
    public ResponseEntity<InteractiveEventsResponse> interactiveEvents(String sessionId, long from, Jwt jwt) {
        return engineService.interactiveEvents(sessionId, from, getToken(jwt));
    }

    public ResponseEntity<Void> interactiveInput(String sessionId, InteractiveInputRequest input, Jwt jwt) {
        return engineService.interactiveInput(sessionId, input, getToken(jwt));
    }

    private void requireReadAccess(UUID snippetId, Jwt jwt) {
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))
                && !validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.READ, getToken(jwt))) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
    }
}
