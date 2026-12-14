package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.dto.rule.RuleView;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleCatalog;
import com.ingsis.snippetManager.model.rule.RuleDefinition;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.rule.UserRule;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class UserRuleService {

    private final RuleRepository ruleRepository;
    private final UserRuleRepository userRuleRepository;
    private final Map<String, Object> ownerLocks = new ConcurrentHashMap<>();

    public UserRuleService(RuleRepository ruleRepository, UserRuleRepository userRuleRepository) {
        this.ruleRepository = ruleRepository;
        this.userRuleRepository = userRuleRepository;
    }

    public void initializeDefaultRules(Jwt ownerToken) {
        for (RuleType type : RuleType.values()) {
            ensureCatalogRules(SnippetAccess.ownerId(ownerToken), type);
        }
    }

    public void ensureCatalogRules(String ownerId, RuleType type) {
        synchronized (ownerLocks.computeIfAbsent(ownerId, k -> new Object())) {
            List<Rule> owned = ruleRepository.findAllByOwnerIdAndType(ownerId, type);
            for (Rule rule : owned) {
                RuleCatalog.byLegacyName(type, rule.getName())
                        .ifPresent(def -> migrateLegacy(rule, def));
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

    private void migrateLegacy(Rule rule, RuleDefinition def) {
        Optional<Object> parsed = RuleCatalog.parse(def.kind(), def.options(), rule.getValue());
        boolean meaningful =
                parsed.map(v -> !(Boolean.FALSE.equals(v) || Integer.valueOf(0).equals(v)))
                        .orElse(false);
        rule.setName(def.name());
        rule.setActive(meaningful);
        if (parsed.isEmpty()) {
            rule.setValue(def.defaultValue());
        }
        ruleRepository.save(rule);
    }

    public List<RuleView> getRulesForUser(Jwt jwt, RuleType type) {
        String ownerId = SnippetAccess.ownerId(jwt);
        ensureCatalogRules(ownerId, type);
        List<UUID> ruleIds = userRuleRepository.findRuleIdsByUserIdAndType(ownerId, type);
        List<String> order = RuleCatalog.of(type).stream().map(RuleDefinition::name).toList();
        Comparator<Rule> catalogOrder =
                Comparator.comparingInt(
                        r -> {
                            int index = order.indexOf(r.getName());
                            return index < 0 ? Integer.MAX_VALUE : index;
                        });
        return ruleRepository.findAllById(ruleIds).stream()
                .sorted(catalogOrder.thenComparing(Rule::getName))
                .map(UserRuleService::toView)
                .toList();
    }

    public static RuleView toView(Rule rule) {
        Optional<RuleDefinition> def = RuleCatalog.find(rule.getType(), rule.getName());
        return new RuleView(
                rule.getId(),
                rule.getName(),
                rule.getValue(),
                rule.isActive(),
                rule.getType(),
                def.map(RuleDefinition::kind)
                        .orElseGet(() -> RuleCatalog.inferKind(rule.getValue())),
                def.map(RuleDefinition::options).orElse(List.of()),
                def.map(RuleDefinition::description).orElse(null),
                def.isEmpty());
    }
}
