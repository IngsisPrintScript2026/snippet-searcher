package com.ingsis.snippetManager.controller.rule;

import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.rule.RuleView;
import com.ingsis.snippetManager.dto.rule.UpdateRuleDTO;
import com.ingsis.snippetManager.model.rule.Rule;
import com.ingsis.snippetManager.model.rule.RuleCatalog;
import com.ingsis.snippetManager.model.rule.RuleDefinition;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.rule.UserRule;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.service.rule.FormatService;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.rule.RuleService;
import com.ingsis.snippetManager.service.rule.UserRuleService;
import com.ingsis.snippetManager.service.rule.ValidationService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/rules")
public class RuleController {

    private final RuleService ruleService;
    private final UserRuleService userRuleService;
    private final LintService lintService;
    private final FormatService formatService;
    private final ValidationService validationService;

    public RuleController(
            RuleService ruleService,
            UserRuleService userRuleService,
            LintService lintService,
            FormatService formatService,
            ValidationService validationService) {
        this.ruleService = ruleService;
        this.userRuleService = userRuleService;
        this.lintService = lintService;
        this.formatService = formatService;
        this.validationService = validationService;
    }

    @PostMapping("/initialize")
    public ResponseEntity<String> initialize(@AuthenticationPrincipal Jwt jwt) {
        userRuleService.initializeDefaultRules(jwt);
        return ResponseEntity.ok("Default rules initialized");
    }

    @PostMapping
    public ResponseEntity<?> createRule(
            @RequestParam String name,
            @RequestParam String value,
            @RequestParam RuleType type,
            @AuthenticationPrincipal Jwt jwt) {
        try {
            return ResponseEntity.ok(
                    UserRuleService.toView(ruleService.createRule(name, value, jwt, type)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/catalog")
    public ResponseEntity<List<RuleDefinition>> getCatalog(@RequestParam RuleType type) {
        return ResponseEntity.ok(RuleCatalog.of(type));
    }

    @PutMapping("/{ruleId}")
    public ResponseEntity<Rule> updateRule(
            @PathVariable UUID ruleId,
            @RequestParam String newValue,
            @AuthenticationPrincipal Jwt jwt) {
        Rule updated = ruleService.updateGlobalRule(ruleId, newValue);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{ruleId}")
    public ResponseEntity<String> deleteRule(
            @PathVariable UUID ruleId, @AuthenticationPrincipal Jwt jwt) {
        try {
            return ResponseEntity.ok(ruleService.deleteRule(ruleId, jwt));
        } catch (NoSuchElementException e) {
            return ResponseEntity.notFound().build();
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/{ruleId}/assign")
    public ResponseEntity<UserRule> assignRule(
            @PathVariable UUID ruleId,
            @RequestParam RuleType type,
            @AuthenticationPrincipal Jwt jwt) {
        UserRule assigned = ruleService.assignRuleToUser(jwt, ruleId, type);
        return ResponseEntity.ok(assigned);
    }

    @DeleteMapping("/{ruleId}/unassign")
    public ResponseEntity<String> removeRule(
            @PathVariable UUID ruleId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(ruleService.removeRuleFromUser(jwt, ruleId));
    }

    @GetMapping
    public ResponseEntity<List<RuleView>> getRules(
            @RequestParam RuleType type, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(userRuleService.getRulesForUser(jwt, type));
    }

    @PutMapping("/update")
    public ResponseEntity<List<Rule>> updateUserRule(
            @RequestBody List<UpdateRuleDTO> newValue, @AuthenticationPrincipal Jwt jwt) {
        try {
            return ResponseEntity.ok(ruleService.updateUserRule(jwt, newValue));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping("/format")
    public ResponseEntity<SnippetStatus> formatSnippet(
            @RequestParam UUID snippetId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(formatService.formatSnippet(snippetId, jwt));
    }

    @GetMapping("/lint")
    public ResponseEntity<ValidationResult> analyzeSnippet(
            @RequestParam UUID snippetId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(lintService.analyzeSnippet(snippetId, jwt));
    }

    @GetMapping("/validate")
    public ResponseEntity<ValidationResult> validateSnippet(
            @RequestParam UUID snippetId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(
                validationService.convertToSimpleSnippetRunAndValidate(snippetId, jwt));
    }
}
