package com.ingsis.snippetManager.service.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.rule.UpdateRuleDTO;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.rule.UserRule;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class RuleServiceFlowsTest {

    private final RuleRepository rules = mock(RuleRepository.class);
    private final UserRuleRepository userRules = mock(UserRuleRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final EngineClient engine = mock(EngineClient.class);
    private final SnippetRepository snippets = mock(SnippetRepository.class);
    private final PermissionClient permissions = mock(PermissionClient.class);
    private final SnippetFormattedRepository formatted = mock(SnippetFormattedRepository.class);
    private final SnippetAccess access = new SnippetAccess(permissions);
    private final Converter converter = new Converter();
    private final LintService lint =
            new LintService(rules, outbox, converter, engine, snippets, access);
    private final FormatService format =
            new FormatService(rules, outbox, converter, engine, snippets, formatted, access);
    private final ValidationService validation = new ValidationService(engine, snippets);
    private final UserRuleService userRuleService = new UserRuleService(rules, userRules);
    private final RuleService service = new RuleService(rules, userRules, lint, format);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
    private final List<Object> events = new java.util.ArrayList<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void outboxBuildsTheEvent() {
        when(outbox.enqueue(any(), any(), anyString(), any()))
                .thenAnswer(
                        i -> {
                            events.add(
                                    ((Function<UUID, Object>) i.getArgument(3))
                                            .apply(UUID.randomUUID()));
                            return UUID.randomUUID();
                        });
        when(snippets.findById(snippet.getId())).thenReturn(Optional.of(snippet));
        when(permissions.getUserSnippets("ana", AuthorizationActions.ALL, "t"))
                .thenReturn(List.of(snippet.getId()));
    }

    private Rule rule(String name, String value, RuleType type, boolean active) {
        Rule rule = withId(new Rule(name, value, "ana", type));
        rule.setActive(active);
        return rule;
    }

    private static Rule withId(Rule rule) {
        org.springframework.test.util.ReflectionTestUtils.setField(rule, "id", UUID.randomUUID());
        return rule;
    }

    @Test
    void changingALintRuleRelintsEverySnippetInTheBackground() {
        Rule camel = rule("identifier_format", "camel case", RuleType.LINT, false);
        when(userRules.findByUserIdAndRuleId("ana", camel.getId()))
                .thenReturn(Optional.of(new UserRule("ana", camel.getId(), RuleType.LINT)));
        when(rules.findById(camel.getId())).thenReturn(Optional.of(camel));
        when(rules.findAllByOwnerIdAndType("ana", RuleType.LINT)).thenReturn(List.of(camel));

        service.updateUserRule(jwt, List.of(new UpdateRuleDTO(camel.getId(), "snake case", true)));

        assertTrue(camel.isActive());
        assertEquals(SnippetStatus.PENDING, snippet.getLintStatus());
        verify(outbox).enqueue(eq(OutboxType.LINT), eq(snippet.getId()), eq("ana"), any());
        assertEquals(1, events.size());
        assertTrue(service.updateUserRule(jwt, List.of()).isEmpty());
    }

    @Test
    void changingAFormatRuleReformatsEverySnippet() {
        Rule spaced = rule("enforce-spacing-around-equals", "true", RuleType.FORMATTING, false);
        when(userRules.findByUserIdAndRuleId(any(), any()))
                .thenReturn(Optional.of(new UserRule("ana", spaced.getId(), RuleType.FORMATTING)));
        when(rules.findById(spaced.getId())).thenReturn(Optional.of(spaced));
        when(formatted.findByOriginalSnippetId(snippet.getId())).thenReturn(Optional.empty());

        service.updateUserRule(jwt, List.of(new UpdateRuleDTO(spaced.getId(), "false", null)));

        assertEquals("false", spaced.getValue());
        assertEquals(SnippetStatus.PENDING, snippet.getFormatStatus());
        verify(formatted).save(any(SnippetFormatted.class));
        verify(outbox).enqueue(eq(OutboxType.FORMAT), eq(snippet.getId()), eq("ana"), any());
    }

    @Test
    void rejectsUpdatesOfRulesTheUserDoesNotHaveOrWithBadValues() {
        UUID other = UUID.randomUUID();
        when(userRules.findByUserIdAndRuleId("ana", other)).thenReturn(Optional.empty());
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateUserRule(jwt, List.of(new UpdateRuleDTO(other, "x", null))));

        Rule lines = rule("line-breaks-before-println", "0", RuleType.FORMATTING, true);
        when(userRules.findByUserIdAndRuleId("ana", lines.getId()))
                .thenReturn(Optional.of(new UserRule("ana", lines.getId(), RuleType.FORMATTING)));
        when(rules.findById(lines.getId())).thenReturn(Optional.of(lines));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.updateUserRule(
                                jwt, List.of(new UpdateRuleDTO(lines.getId(), "7", null))));
    }

    @Test
    void deletesOnlyOwnCustomRules() {
        Rule custom = rule("indent-size", "2", RuleType.FORMATTING, true);
        Rule catalog = rule("indent-inside-if", "4", RuleType.FORMATTING, true);
        Rule foreign = withId(new Rule("indent-size", "2", "pepe", RuleType.FORMATTING));
        when(rules.findById(custom.getId())).thenReturn(Optional.of(custom));
        when(rules.findById(catalog.getId())).thenReturn(Optional.of(catalog));
        when(rules.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        assertEquals("Rule deleted", service.deleteRule(custom.getId(), jwt));
        assertThrows(IllegalStateException.class, () -> service.deleteRule(catalog.getId(), jwt));
        assertThrows(SecurityException.class, () -> service.deleteRule(foreign.getId(), jwt));
        assertThrows(
                NoSuchElementException.class, () -> service.deleteRule(UUID.randomUUID(), jwt));
    }

    @Test
    void legacyEndpointsStillWork() {
        Rule rule = rule("indent-inside-if", "4", RuleType.FORMATTING, true);
        when(rules.findById(rule.getId())).thenReturn(Optional.of(rule));
        when(rules.save(any())).thenAnswer(i -> i.getArgument(0));
        assertEquals("2", service.updateGlobalRule(rule.getId(), "2").getValue());
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateGlobalRule(UUID.randomUUID(), "2"));

        when(userRules.save(any())).thenAnswer(i -> i.getArgument(0));
        assertEquals(
                rule.getId(),
                service.assignRuleToUser(jwt, rule.getId(), RuleType.LINT).getRuleId());
        when(userRules.deleteByUserIdAndRuleId("ana", rule.getId())).thenReturn(1).thenReturn(0);
        assertEquals("Rule removed", service.removeRuleFromUser(jwt, rule.getId()));
        assertEquals("Rule not assigned", service.removeRuleFromUser(jwt, rule.getId()));
    }
}
