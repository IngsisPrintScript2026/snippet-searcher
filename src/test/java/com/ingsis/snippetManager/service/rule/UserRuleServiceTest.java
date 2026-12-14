package com.ingsis.snippetManager.service.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleCatalog;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;

class UserRuleServiceTest {

    private static final String OWNER = "auth0|owner";

    private final RuleRepository ruleRepository = mock(RuleRepository.class);
    private final UserRuleRepository userRuleRepository = mock(UserRuleRepository.class);
    private final RuleService service =
            new RuleService(ruleRepository, userRuleRepository, null, null);
    private final UserRuleService userRuleService =
            new UserRuleService(ruleRepository, userRuleRepository);

    private static Jwt jwt() {
        return Jwt.withTokenValue("t").header("alg", "none").claim("sub", OWNER).build();
    }

    private static Rule rule(String name, String value, RuleType type, boolean active) {
        Rule rule = new Rule(name, value, OWNER, type);
        rule.setActive(active);
        return rule;
    }

    @Test
    void newUserGetsTheWholeCatalogInactiveWithDefaults() {
        when(ruleRepository.findAllByOwnerIdAndType(eq(OWNER), any())).thenReturn(List.of());

        for (RuleType type : RuleType.values()) {
            userRuleService.ensureCatalogRules(OWNER, type);
        }

        ArgumentCaptor<Rule> saved = ArgumentCaptor.forClass(Rule.class);
        verify(ruleRepository, org.mockito.Mockito.times(RuleCatalog.ALL.size()))
                .save(saved.capture());
        assertEquals(
                RuleCatalog.ALL.stream().map(d -> d.name()).collect(Collectors.toSet()),
                saved.getAllValues().stream().map(Rule::getName).collect(Collectors.toSet()));
        assertTrue(saved.getAllValues().stream().noneMatch(Rule::isActive));
        Rule indent =
                saved.getAllValues().stream()
                        .filter(r -> r.getName().equals("indent-inside-if"))
                        .findFirst()
                        .orElseThrow();
        assertEquals("4", indent.getValue());
    }

    @Test
    void legacyRulesAreRenamedAndOnlyMeaningfulOnesStayActive() {
        Rule spaced = rule("isAssignationSpaced", "true", RuleType.FORMATTING, false);
        Rule lines = rule("printlnSeparationLines", "0", RuleType.FORMATTING, false);
        Rule identifier = rule("identifierFormat", "null", RuleType.LINT, false);
        when(ruleRepository.findAllByOwnerIdAndType(OWNER, RuleType.FORMATTING))
                .thenReturn(new ArrayList<>(List.of(spaced, lines)));
        when(ruleRepository.findAllByOwnerIdAndType(OWNER, RuleType.LINT))
                .thenReturn(new ArrayList<>(List.of(identifier)));

        for (RuleType type : RuleType.values()) {
            userRuleService.ensureCatalogRules(OWNER, type);
        }

        assertEquals("enforce-spacing-around-equals", spaced.getName());
        assertTrue(spaced.isActive());
        assertEquals("line-breaks-after-println", lines.getName());
        assertFalse(lines.isActive());
        assertEquals("identifier_format", identifier.getName());
        assertEquals("camel case", identifier.getValue());
        assertFalse(identifier.isActive());
    }
}
