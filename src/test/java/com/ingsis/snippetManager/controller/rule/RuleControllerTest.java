package com.ingsis.snippetManager.controller.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.dto.rule.UpdateRuleDTO;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.RuleService;
import com.ingsis.snippetManager.service.rule.UserRuleService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

class RuleControllerTest {

    private final RuleService service = mock(RuleService.class);
    private final UserRuleService userRules = mock(UserRuleService.class);
    private final FormatService format = mock(FormatService.class);
    private final RuleController controller = new RuleController(service, userRules, format);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID ruleId = UUID.randomUUID();

    @Test
    void createAnswers200409Or400() {
        Rule rule = new Rule("indent-size", "2", "ana", RuleType.FORMATTING);
        when(service.createRule("indent-size", "2", jwt, RuleType.FORMATTING))
                .thenReturn(rule)
                .thenThrow(new IllegalStateException("ya existe"))
                .thenThrow(new IllegalArgumentException("valor"));
        assertEquals(
                HttpStatus.OK,
                controller
                        .createRule("indent-size", "2", RuleType.FORMATTING, jwt)
                        .getStatusCode());
        assertEquals(
                HttpStatus.CONFLICT,
                controller
                        .createRule("indent-size", "2", RuleType.FORMATTING, jwt)
                        .getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller
                        .createRule("indent-size", "2", RuleType.FORMATTING, jwt)
                        .getStatusCode());
    }

    @Test
    void deleteAnswers200404403Or400() {
        when(service.deleteRule(ruleId, jwt))
                .thenReturn("ok")
                .thenThrow(new NoSuchElementException())
                .thenThrow(new SecurityException())
                .thenThrow(new IllegalStateException("catálogo"));
        assertEquals(HttpStatus.OK, controller.deleteRule(ruleId, jwt).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.deleteRule(ruleId, jwt).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.deleteRule(ruleId, jwt).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.deleteRule(ruleId, jwt).getStatusCode());
    }

    @Test
    void otherEndpointsDelegate() {
        assertEquals(HttpStatus.OK, controller.initialize(jwt).getStatusCode());
        when(userRules.getRulesForUser(jwt, RuleType.LINT)).thenReturn(List.of());
        assertEquals(List.of(), controller.getRules(RuleType.LINT, jwt).getBody());

        List<UpdateRuleDTO> update = List.of(new UpdateRuleDTO(ruleId, "true", true));
        when(service.updateUserRule(jwt, update))
                .thenReturn(List.of())
                .thenThrow(new IllegalArgumentException());
        assertEquals(HttpStatus.OK, controller.updateUserRule(update, jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST, controller.updateUserRule(update, jwt).getStatusCode());

        UUID snippet = UUID.randomUUID();
        when(format.formatSnippet(snippet, jwt)).thenReturn(SnippetStatus.PASSED);
        assertEquals(SnippetStatus.PASSED, controller.formatSnippet(snippet, jwt).getBody());
    }
}
