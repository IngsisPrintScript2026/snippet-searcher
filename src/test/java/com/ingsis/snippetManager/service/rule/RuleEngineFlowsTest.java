package com.ingsis.snippetManager.service.rule;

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

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.rule.RuleView;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.rule.UserRuleRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class RuleEngineFlowsTest {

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
    void listsTheRulesInCatalogOrderAndCompletesTheCatalog() {
        Rule custom = rule("indent-size", "2", RuleType.FORMATTING, true);
        Rule indent = rule("indent-inside-if", "4", RuleType.FORMATTING, false);
        when(rules.findAllByOwnerIdAndType("ana", RuleType.FORMATTING))
                .thenReturn(List.of(custom, indent));
        when(rules.findAllById(any())).thenReturn(List.of(custom, indent));

        List<RuleView> views = userRuleService.getRulesForUser(jwt, RuleType.FORMATTING);

        assertEquals("indent-inside-if", views.get(0).name());
        assertTrue(views.get(views.size() - 1).custom());
        userRuleService.initializeDefaultRules(jwt);
        verify(rules, org.mockito.Mockito.atLeastOnce()).save(any(Rule.class));
    }

    @Test
    void validatesLintsAndFormatsThroughTheEngine() {
        SimpleRunSnippet run =
                new SimpleRunSnippet(snippet.getId(), SupportedLanguage.PRINTSCRIPT, "1.0");
        when(engine.validate(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new ValidationResult(null, true)));
        assertTrue(validation.validateSnippet(run, jwt).valid());
        assertTrue(validation.convertToSimpleSnippetRunAndValidate(snippet.getId(), jwt).valid());
        when(engine.validate(any(), eq("t"))).thenReturn(ResponseEntity.badRequest().build());
        assertThrows(IllegalArgumentException.class, () -> validation.validateSnippet(run, jwt));

        when(engine.analyze(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new ValidationResult("my_var", false)));
        assertFalse(lint.analyzeSnippet(snippet.getId(), jwt).valid());
        when(engine.analyze(any(), eq("t")))
                .thenReturn(ResponseEntity.internalServerError().build());
        assertThrows(
                IllegalArgumentException.class, () -> lint.analyzeSnippet(snippet.getId(), jwt));

        when(formatted.findByOriginalSnippetId(snippet.getId())).thenReturn(Optional.empty());
        when(engine.format(any(), eq("t")))
                .thenReturn(ResponseEntity.internalServerError().build());
        assertEquals(SnippetStatus.FAILED, format.formatSnippet(snippet.getId(), jwt));
        verify(formatted, never()).save(any());
    }

    @Test
    void lintingASnippetSetsItsOwnerIfMissing() {
        Snippet orphan = new Snippet(UUID.randomUUID(), "o", "", "printscript", "1.0");
        lint.lintSnippet(orphan, jwt);
        assertEquals("ana", orphan.getOwnerId());
        lint.runLintRulesForUser(jwt);
        assertEquals(2, events.size());
    }
}
