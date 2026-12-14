package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.dto.rule.UpdateRuleDTO;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleCatalog;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.rule.UserRule;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RuleService {

    private final RuleRepository ruleRepository;
    private final UserRuleRepository userRuleRepository;
    private final LintService lintService;
    private final FormatService formatService;

    public RuleService(
            RuleRepository ruleRepository,
            UserRuleRepository userRuleRepository,
            LintService lintService,
            FormatService formatService) {
        this.ruleRepository = ruleRepository;
        this.userRuleRepository = userRuleRepository;
        this.lintService = lintService;
        this.formatService = formatService;
    }

    public Rule createRule(String name, String value, Jwt ownerToken, RuleType type) {
        String ownerId = SnippetAccess.ownerId(ownerToken);
        if (name == null || name.isBlank() || value == null || value.isBlank()) {
            throw new IllegalArgumentException("La regla necesita un nombre y un valor");
        }
        String ruleName = name.trim();
        if (ruleRepository.findAllByOwnerIdAndType(ownerId, type).stream()
                .anyMatch(r -> r.getName().equals(ruleName))) {
            throw new IllegalStateException("Ya tenés la regla " + ruleName);
        }
        checkValue(type, ruleName, value);
        Rule rule = new Rule(ruleName, value.trim(), ownerId, type);
        rule.setActive(true);
        ruleRepository.save(rule);
        userRuleRepository.save(new UserRule(ownerId, rule.getId(), type));
        return rule;
    }

    private static void checkValue(RuleType type, String name, String value) {
        RuleCatalog.find(type, name)
                .filter(def -> RuleCatalog.parse(def.kind(), def.options(), value).isEmpty())
                .ifPresent(
                        def -> {
                            throw new IllegalArgumentException(
                                    "Valor inválido para " + name + ": " + value);
                        });
    }

    public Rule updateGlobalRule(UUID ruleId, String value) {
        Rule rule =
                ruleRepository
                        .findById(ruleId)
                        .orElseThrow(() -> new IllegalArgumentException("Rule not found"));
        rule.setValue(value);
        return ruleRepository.save(rule);
    }

    @Transactional
    public String deleteRule(UUID ruleId, Jwt jwt) {
        Rule rule =
                ruleRepository
                        .findById(ruleId)
                        .orElseThrow(() -> new NoSuchElementException("Rule not found"));
        if (!rule.getOwnerId().equals(SnippetAccess.ownerId(jwt))) {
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
        UserRule userRule = new UserRule(SnippetAccess.ownerId(userId), ruleId, type);
        return userRuleRepository.save(userRule);
    }

    @Transactional
    public String removeRuleFromUser(Jwt jwt, UUID ruleId) {
        int removed =
                userRuleRepository.deleteByUserIdAndRuleId(SnippetAccess.ownerId(jwt), ruleId);
        return removed > 0 ? "Rule removed" : "Rule not assigned";
    }

    @Transactional
    public List<Rule> updateUserRule(Jwt jwt, List<UpdateRuleDTO> newValue) {
        String ownerId = SnippetAccess.ownerId(jwt);
        List<Rule> updatedRules = new ArrayList<>();
        for (UpdateRuleDTO dto : newValue) {
            updatedRules.add(applyUpdate(ownerId, dto));
        }
        ruleRepository.saveAll(updatedRules);
        if (updatedRules.isEmpty()) {
            return updatedRules;
        }
        if (updatedRules.getLast().getType() == RuleType.FORMATTING) {
            formatService.runFormatRulesForUser(jwt);
        } else {
            lintService.runLintRulesForUser(jwt);
        }
        return updatedRules;
    }

    private Rule applyUpdate(String ownerId, UpdateRuleDTO dto) {
        userRuleRepository
                .findByUserIdAndRuleId(ownerId, dto.ruleId())
                .orElseThrow(
                        () ->
                                new IllegalArgumentException(
                                        "User does not have rule " + dto.ruleId()));
        Rule rule =
                ruleRepository
                        .findById(dto.ruleId())
                        .orElseThrow(() -> new IllegalArgumentException("Rule not found"));
        if (dto.value() != null) {
            checkValue(rule.getType(), rule.getName(), dto.value());
            rule.setValue(dto.value());
        }
        if (dto.active() != null) {
            rule.setActive(dto.active());
        }
        return rule;
    }
}
