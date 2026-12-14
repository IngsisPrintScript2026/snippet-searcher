package com.ingsis.snippetManager.service.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.response.FormatterSupportedRules;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class RuleServiceTest {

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
        SnippetRepository snippets = mock(SnippetRepository.class);
        EngineClient engine = mock(EngineClient.class);
        SnippetFormattedRepository formatted = mock(SnippetFormattedRepository.class);
        FormatService formatter =
                new FormatService(
                        ruleRepository, null, new Converter(), engine, snippets, formatted, null);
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
