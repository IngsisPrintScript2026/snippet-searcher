package com.ingsis.snippetManager.intermediate.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.FormatterSupportedRules;
import com.ingsis.snippetManager.intermediate.rules.model.Rule;
import com.ingsis.snippetManager.intermediate.rules.model.RuleCatalog;
import com.ingsis.snippetManager.intermediate.rules.model.RuleType;
import com.ingsis.snippetManager.intermediate.rules.repositories.RuleRepository;
import com.ingsis.snippetManager.intermediate.rules.repositories.UserRuleRepository;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import com.ingsis.snippetManager.snippet.dto.Converter;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormatted;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * US #11 and #14: every PrintScript rule is loaded for the user, can be turned on or off, new ones
 * can be added, and only the active ones reach the engine.
 */
class RuleServiceTest {

    private static final String OWNER = "auth0|owner";

    private final RuleRepository ruleRepository = mock(RuleRepository.class);
    private final UserRuleRepository userRuleRepository = mock(UserRuleRepository.class);
    private final RuleService service =
            new RuleService(
                    ruleRepository,
                    userRuleRepository,
                    null,
                    new Converter(),
                    null,
                    null,
                    null,
                    null,
                    null);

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
            service.ensureCatalogRules(OWNER, type);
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
            service.ensureCatalogRules(OWNER, type);
        }

        assertEquals("enforce-spacing-around-equals", spaced.getName());
        assertTrue(spaced.isActive());
        assertEquals("line-breaks-after-println", lines.getName());
        assertFalse(lines.isActive());
        assertEquals("identifier_format", identifier.getName());
        assertEquals("camel case", identifier.getValue());
        assertFalse(identifier.isActive());
    }

    @Test
    void customRulesStartActiveAndCannotBeDuplicated() {
        when(ruleRepository.findAllByOwnerIdAndType(OWNER, RuleType.FORMATTING))
                .thenReturn(List.of(rule("indent-size", "2", RuleType.FORMATTING, true)));

        Rule created =
                service.createRule("space-around-operators", "true", jwt(), RuleType.FORMATTING);

        assertTrue(created.isActive());
        assertThrows(
                IllegalStateException.class,
                () -> service.createRule("indent-size", "4", jwt(), RuleType.FORMATTING));
    }

    @Test
    void catalogValuesAreValidated() {
        when(ruleRepository.findAllByOwnerIdAndType(anyString(), any())).thenReturn(List.of());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.createRule("identifier_format", "kebab case", jwt(), RuleType.LINT));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.createRule("indent-inside-if", "mucho", jwt(), RuleType.FORMATTING));
        // The consigna allows 0, 1 or 2 line breaks around println.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.createRule(
                                "line-breaks-before-println", "3", jwt(), RuleType.FORMATTING));
        verify(ruleRepository, never()).save(any());
    }

    @Test
    void onlyActiveRulesReachPrintScriptWithTypedValues() throws Exception {
        List<Rule> rules =
                List.of(
                        rule("enforce-spacing-around-equals", "true", RuleType.FORMATTING, true),
                        rule("indent-inside-if", "2", RuleType.FORMATTING, true),
                        rule("if-brace-below-line", "true", RuleType.FORMATTING, false),
                        rule("indent-size", "8", RuleType.FORMATTING, true),
                        rule("line-breaks-after-println", "muchas", RuleType.FORMATTING, true));

        FormatterSupportedRules config = new Converter().convertToFormatterRules(rules);

        assertEquals(
                Map.of(
                        "enforce-spacing-around-equals",
                        true,
                        "indent-inside-if",
                        2,
                        "indent-size",
                        8),
                config.config());
        assertEquals(
                "{\"enforce-spacing-around-equals\":true,\"indent-inside-if\":2,\"indent-size\":8}",
                new ObjectMapper().writeValueAsString(config));
    }

    @Test
    void formattingTheSameSnippetTwiceKeepsASingleFormattedCopy() {
        SnippetRepo snippets = mock(SnippetRepo.class);
        EngineService engine = mock(EngineService.class);
        SnippetFormattedInterface formatted = mock(SnippetFormattedInterface.class);
        RuleService formatter =
                new RuleService(
                        ruleRepository,
                        userRuleRepository,
                        null,
                        new Converter(),
                        engine,
                        snippets,
                        null,
                        formatted,
                        mock(AssetService.class));
        UUID snippetId = UUID.randomUUID();
        when(snippets.findById(snippetId))
                .thenReturn(Optional.of(new Snippet("s", "", "printscript", "1.0")));
        when(engine.format(any(), anyString())).thenReturn(ResponseEntity.ok(UUID.randomUUID()));
        AtomicReference<SnippetFormatted> stored = new AtomicReference<>();
        when(formatted.findByOriginalSnippetId(snippetId))
                .thenAnswer(i -> Optional.ofNullable(stored.get()));
        when(formatted.save(any()))
                .thenAnswer(
                        i -> {
                            stored.set(i.getArgument(0));
                            return i.getArgument(0);
                        });

        formatter.formatSnippet(snippetId, jwt());
        formatter.formatSnippet(snippetId, jwt());

        verify(formatted, org.mockito.Mockito.times(1)).save(any());
    }
}
