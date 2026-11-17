package com.ingsis.snippetManager.intermediate.rules;

import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.request.FormatRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.LintRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.SimpleRunSnippet;
import com.ingsis.snippetManager.intermediate.engine.dto.response.ValidationResult;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.FormatterSupportedRules;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.LintSupportedRules;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.model.Rule;
import com.ingsis.snippetManager.intermediate.rules.model.RuleCatalog;
import com.ingsis.snippetManager.intermediate.rules.model.RuleDefinition;
import com.ingsis.snippetManager.intermediate.rules.model.RuleType;
import com.ingsis.snippetManager.intermediate.rules.model.UserRule;
import com.ingsis.snippetManager.intermediate.rules.model.dto.RuleView;
import com.ingsis.snippetManager.intermediate.rules.model.dto.UpdateRuleDTO;
import com.ingsis.snippetManager.intermediate.rules.repositories.RuleRepository;
import com.ingsis.snippetManager.intermediate.rules.repositories.UserRuleRepository;
import com.ingsis.snippetManager.outbox.OutboxService;
import com.ingsis.snippetManager.outbox.OutboxType;
import com.ingsis.snippetManager.redis.dto.request.FormatRequestEvent;
import com.ingsis.snippetManager.redis.dto.request.LintRequestEvent;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import com.ingsis.snippetManager.snippet.dto.Converter;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormatted;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RuleService {

    private static final Logger logger = LoggerFactory.getLogger(RuleService.class);
    private final RuleRepository ruleRepository;
    private final UserRuleRepository userRuleRepository;
    private final OutboxService outboxService;
    private final Converter converter;
    private final EngineService engineService;
    private final SnippetRepo snippetRepo;
    private final SnippetFormattedInterface snippetFormattedInterface;
    private final UserPermissionService userPermissionService;
    private final AssetService assetService;
    private final Map<String, Object> ownerLocks = new ConcurrentHashMap<>();

    public RuleService(RuleRepository ruleRepository, UserRuleRepository userRuleRepository,
            OutboxService outboxService, Converter converter, EngineService engineService, SnippetRepo snippetRepo,
            UserPermissionService userPermissionService, SnippetFormattedInterface snippetFormattedInterface,
            AssetService assetService) {
        this.ruleRepository = ruleRepository;
        this.userRuleRepository = userRuleRepository;
        this.outboxService = outboxService;
        this.converter = converter;
        this.engineService = engineService;
        this.snippetRepo = snippetRepo;
        this.userPermissionService = userPermissionService;
        this.snippetFormattedInterface = snippetFormattedInterface;
        this.assetService = assetService;
    }

    private String getToken(Jwt token) {
        return token.getTokenValue();
    }

    private static String getOwnerId(Jwt jwt) {
        return jwt.getClaimAsString("sub");
    }

    public void initializeDefaultRules(Jwt ownerToken) {
        for (RuleType type : RuleType.values()) {
            ensureCatalogRules(getOwnerId(ownerToken), type);
        }
    }

    /**
     * Gives the user every catalog rule of the type they do not have yet (inactive,
     * with its default value) and renames rules saved under the pre-catalog names.
     * Safe to call on every read: it only writes what is missing. The UI asks for
     * both types at once, so calls for the same user are serialized; each save
     * commits inside the lock (no surrounding transaction), or two calls would both
     * see a rule missing.
     */
    public void ensureCatalogRules(String ownerId, RuleType type) {
        synchronized (ownerLocks.computeIfAbsent(ownerId, k -> new Object())) {
            List<Rule> owned = ruleRepository.findAllByOwnerIdAndType(ownerId, type);
            for (Rule rule : owned) {
                RuleCatalog.byLegacyName(type, rule.getName()).ifPresent(def -> migrateLegacy(rule, def));
            }
            Set<String> names = owned.stream().map(Rule::getName).collect(Collectors.toSet());
            for (RuleDefinition def : RuleCatalog.of(type)) {
                if (!names.contains(def.name())) {
                    Rule rule = new Rule(def.name(), def.defaultValue(), ownerId, type);
                    ruleRepository.save(rule);
                    userRuleRepository.save(new UserRule(ownerId, rule.getId(), type));
                }
            }
        }
    }

    /**
     * Old rules were always sent; keep on the ones whose value meant something.
     */
    private void migrateLegacy(Rule rule, RuleDefinition def) {
        Optional<Object> parsed = RuleCatalog.parse(def.kind(), def.options(), rule.getValue());
        boolean meaningful = parsed.map(v -> !(Boolean.FALSE.equals(v) || Integer.valueOf(0).equals(v))).orElse(false);
        rule.setName(def.name());
        rule.setActive(meaningful);
        if (parsed.isEmpty()) {
            rule.setValue(def.defaultValue());
        }
        ruleRepository.save(rule);
    }

    /**
     * Adds a rule the catalog does not list: any PrintScript config key, sent as
     * is. It starts active.
     */
    public Rule createRule(String name, String value, Jwt ownerToken, RuleType type) {
        String ownerId = getOwnerId(ownerToken);
        if (name == null || name.isBlank() || value == null || value.isBlank()) {
            throw new IllegalArgumentException("La regla necesita un nombre y un valor");
        }
        String ruleName = name.trim();
        boolean exists = ruleRepository.findAllByOwnerIdAndType(ownerId, type).stream()
                .anyMatch(r -> r.getName().equals(ruleName));
        if (exists) {
            throw new IllegalStateException("Ya tenés la regla " + ruleName);
        }
        RuleDefinition def = RuleCatalog.find(type, ruleName).orElse(null);
        if (def != null && RuleCatalog.parse(def.kind(), def.options(), value).isEmpty()) {
            throw new IllegalArgumentException("Valor inválido para " + ruleName + ": " + value);
        }

        Rule rule = new Rule(ruleName, value.trim(), ownerId, type);
        rule.setActive(true);
        ruleRepository.save(rule);
        userRuleRepository.save(new UserRule(ownerId, rule.getId(), type));
        return rule;
    }

    public Rule updateGlobalRule(UUID ruleId, String value) {
        Rule rule = ruleRepository.findById(ruleId).orElseThrow(() -> new IllegalArgumentException("Rule not found"));
        rule.setValue(value);
        return ruleRepository.save(rule);
    }

    /** Deletes a rule the user added; catalog rules are deactivated instead. */
    @Transactional
    public String deleteRule(UUID ruleId, Jwt jwt) {
        Rule rule = ruleRepository.findById(ruleId).orElseThrow(() -> new NoSuchElementException("Rule not found"));
        if (!rule.getOwnerId().equals(getOwnerId(jwt))) {
            throw new SecurityException();
        }
        if (RuleCatalog.find(rule.getType(), rule.getName()).isPresent()) {
            throw new IllegalStateException("Las reglas de PrintScript no se borran: desactivala");
        }
        ruleRepository.deleteById(ruleId);
        userRuleRepository.deleteAllByRuleId(ruleId);
        return "Rule deleted";
    }

    public UserRule assignRuleToUser(Jwt userId, UUID ruleId, RuleType type) {
        UserRule userRule = new UserRule(getOwnerId(userId), ruleId, type);
        return userRuleRepository.save(userRule);
    }

    @Transactional
    public String removeRuleFromUser(Jwt jwt, UUID ruleId) {
        int removed = userRuleRepository.deleteByUserIdAndRuleId(getOwnerId(jwt), ruleId);
        return removed > 0 ? "Rule removed" : "Rule not assigned";
    }

    public List<RuleView> getRulesForUser(Jwt jwt, RuleType type) {
        String ownerId = getOwnerId(jwt);
        ensureCatalogRules(ownerId, type);
        List<UUID> ruleIds = userRuleRepository.findRuleIdsByUserIdAndType(ownerId, type);
        List<Rule> rules = ruleRepository.findAllById(ruleIds);
        Comparator<Rule> catalogOrder = Comparator.comparingInt(r -> {
            int index = RuleCatalog.of(type).stream().map(RuleDefinition::name).toList().indexOf(r.getName());
            return index < 0 ? Integer.MAX_VALUE : index;
        });
        return rules.stream().sorted(catalogOrder.thenComparing(Rule::getName)).map(RuleService::toView).toList();
    }

    static RuleView toView(Rule rule) {
        Optional<RuleDefinition> def = RuleCatalog.find(rule.getType(), rule.getName());
        return new RuleView(rule.getId(), rule.getName(), rule.getValue(), rule.isActive(), rule.getType(),
                def.map(RuleDefinition::kind).orElseGet(() -> RuleCatalog.inferKind(rule.getValue())),
                def.map(RuleDefinition::options).orElse(List.of()), def.map(RuleDefinition::description).orElse(null),
                def.isEmpty());
    }

    public void runLintRulesForUser(Jwt jwt) {
        List<UUID> snippets = userPermissionService.getUserSnippets(getOwnerId(jwt), AuthorizationActions.ALL,
                getToken(jwt));
        for (UUID snippet : snippets) {
            Snippet snippetToLint = snippetRepo.findById(snippet)
                    .orElseThrow(() -> new IllegalArgumentException("Snippet not found"));
            lintSnippet(snippetToLint, jwt);
        }
    }

    /**
     * Marks the snippet PENDING and stores its lint request (with the owner's
     * rules) in the outbox; the relay publishes it. The result comes back through
     * LintResultConsumer, which updates lintStatus (the validity shown in the list,
     * US #5).
     */
    public void lintSnippet(Snippet snippetToLint, Jwt jwt) {
        // Only the owner triggers a lint (create, update or a rule change of theirs).
        lintSnippet(snippetToLint, getOwnerId(jwt));
    }

    /**
     * Same as above for the background jobs, which know the owner but have no JWT.
     */
    public void lintSnippet(Snippet snippetToLint, String ownerId) {
        if (snippetToLint.getOwnerId() == null) {
            snippetToLint.setOwnerId(ownerId);
        }
        snippetToLint.setLintStatus(SnippetStatus.PENDING);
        snippetToLint.setLintViolations(List.of());
        snippetRepo.save(snippetToLint);
        List<Rule> rules = ruleRepository.findAllByOwnerIdAndType(ownerId, RuleType.LINT);
        LintSupportedRules lintRules = converter.convertToLintRules(rules);
        outboxService.enqueue(OutboxType.LINT, snippetToLint.getId(), ownerId,
                eventId -> new LintRequestEvent(eventId, ownerId, snippetToLint.getId(),
                        SupportedLanguage.valueOf(snippetToLint.getLanguage().toUpperCase()), lintRules,
                        snippetToLint.getVersion()));
    }

    public void runFormatRulesForUser(Jwt jwt) {
        List<UUID> snippets = userPermissionService.getUserSnippets(getOwnerId(jwt), AuthorizationActions.ALL,
                getToken(jwt));
        for (UUID snippet : snippets) {
            Snippet snippetToFormat = snippetRepo.findById(snippet)
                    .orElseThrow(() -> new IllegalArgumentException("Snippet not found"));
            snippetToFormat.setFormatStatus(SnippetStatus.PENDING);
            snippetRepo.save(snippetToFormat);
            List<Rule> rules = ruleRepository.findAllByOwnerIdAndType(getOwnerId(jwt), RuleType.FORMATTING);
            FormatterSupportedRules formatRules = converter.convertToFormatterRules(rules);
            UUID formatId = snippetFormattedInterface.findByOriginalSnippetId(snippet)
                    .map(SnippetFormatted::getFormattedSnippetId).orElseGet(() -> {
                        UUID newFormatId = UUID.randomUUID();
                        snippetFormattedInterface.save(new SnippetFormatted(snippet, newFormatId));
                        return newFormatId;
                    });
            String ownerId = getOwnerId(jwt);
            outboxService.enqueue(OutboxType.FORMAT, snippet, ownerId,
                    eventId -> new FormatRequestEvent(eventId, ownerId, snippet, formatId,
                            SupportedLanguage.valueOf(snippetToFormat.getLanguage().toUpperCase()),
                            snippetToFormat.getVersion(), formatRules));
        }
    }

    @Transactional
    public List<Rule> updateUserRule(Jwt jwt, List<UpdateRuleDTO> newValue) {
        String ownerId = getOwnerId(jwt);

        if (newValue.isEmpty())
            return List.of();

        List<Rule> updatedRules = new ArrayList<>();

        for (UpdateRuleDTO dto : newValue) {

            userRuleRepository.findByUserIdAndRuleId(ownerId, dto.ruleId())
                    .orElseThrow(() -> new IllegalArgumentException("User does not have rule " + dto.ruleId()));

            Rule rule = ruleRepository.findById(dto.ruleId())
                    .orElseThrow(() -> new IllegalArgumentException("Rule not found"));

            if (dto.value() != null) {
                RuleCatalog.find(rule.getType(), rule.getName())
                        .filter(def -> RuleCatalog.parse(def.kind(), def.options(), dto.value()).isEmpty())
                        .ifPresent(def -> {
                            throw new IllegalArgumentException(
                                    "Valor inválido para " + rule.getName() + ": " + dto.value());
                        });
                rule.setValue(dto.value());
            }
            if (dto.active() != null) {
                rule.setActive(dto.active());
            }
            updatedRules.add(rule);
        }
        ruleRepository.saveAll(updatedRules);
        if (updatedRules.isEmpty()) {
            return updatedRules;
        }

        RuleType type = updatedRules.getLast().getType();
        if (type == RuleType.FORMATTING) {
            runFormatRulesForUser(jwt);
        } else if (type == RuleType.LINT) {
            runLintRulesForUser(jwt);
        }

        return updatedRules;
    }

    public SnippetStatus formatSnippet(UUID snippetId, Jwt token) {

        Snippet snippet = snippetRepo.findById(snippetId).orElseThrow(() -> new RuntimeException("Snippet not found"));

        List<Rule> rules = ruleRepository.findAllByOwnerIdAndType(getOwnerId(token), RuleType.FORMATTING);

        FormatterSupportedRules formatterRules = converter.convertToFormatterRules(rules);

        Optional<SnippetFormatted> existing = snippetFormattedInterface.findByOriginalSnippetId(snippetId);
        UUID formatId = existing.map(SnippetFormatted::getFormattedSnippetId).orElseGet(UUID::randomUUID);

        assetService.saveOriginalSnippet(snippetId, formatId);

        FormatRequestDTO dto = new FormatRequestDTO(snippetId, formatId, snippet.getVersion(),
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()), formatterRules);

        ResponseEntity<UUID> response = engineService.format(dto, getToken(token));

        if (!response.getStatusCode().is2xxSuccessful()) {
            return SnippetStatus.FAILED;
        }

        if (existing.isEmpty()) {
            snippetFormattedInterface.save(new SnippetFormatted(snippetId, formatId));
        }

        return SnippetStatus.PASSED;
    }
    public ValidationResult validateSnippet(SimpleRunSnippet dto, Jwt token) {
        ResponseEntity<ValidationResult> result = engineService.validate(dto, getToken(token));
        if (!result.getStatusCode().is2xxSuccessful() || result.getBody() == null) {
            throw new IllegalArgumentException("Snippet validation failed");
        }
        return result.getBody();
    }

    public ValidationResult analyzeSnippet(UUID snippetId, Jwt token) {
        Snippet snippet = snippetRepo.findById(snippetId).orElseThrow(() -> new RuntimeException("Test not found"));
        List<Rule> rules = ruleRepository.findAllByOwnerIdAndType(getOwnerId(token), RuleType.LINT);
        LintSupportedRules lintRules = converter.convertToLintRules(rules);
        LintRequestDTO dto = new LintRequestDTO(snippetId,
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()), snippet.getVersion(), lintRules);
        ResponseEntity<ValidationResult> result = engineService.analyze(dto, getToken(token));
        if (!result.getStatusCode().is2xxSuccessful() || result.getBody() == null) {
            throw new IllegalArgumentException("Snippet validation failed");
        }
        return result.getBody();
    }

    public ValidationResult convertToSimpleSnippetRunAndValidate(UUID snippetId, Jwt jwt) {
        Snippet snippet = snippetRepo.findById(snippetId).orElseThrow(() -> new RuntimeException("Test not found"));
        return validateSnippet(new SimpleRunSnippet(snippetId,
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()), snippet.getVersion()), jwt);
    }
}
