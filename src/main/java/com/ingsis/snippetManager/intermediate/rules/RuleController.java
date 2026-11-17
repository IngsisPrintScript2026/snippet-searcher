package com.ingsis.snippetManager.intermediate.rules;

import com.ingsis.snippetManager.intermediate.engine.dto.response.ValidationResult;
import com.ingsis.snippetManager.intermediate.rules.model.Rule;
import com.ingsis.snippetManager.intermediate.rules.model.RuleCatalog;
import com.ingsis.snippetManager.intermediate.rules.model.RuleDefinition;
import com.ingsis.snippetManager.intermediate.rules.model.RuleType;
import com.ingsis.snippetManager.intermediate.rules.model.UserRule;
import com.ingsis.snippetManager.intermediate.rules.model.dto.RuleView;
import com.ingsis.snippetManager.intermediate.rules.model.dto.UpdateRuleDTO;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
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

    public RuleController(RuleService ruleService) {
        this.ruleService = ruleService;
    }

    @PostMapping("/initialize")
    public ResponseEntity<String> initialize(@AuthenticationPrincipal Jwt jwt) {
        ruleService.initializeDefaultRules(jwt);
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
                    RuleService.toView(ruleService.createRule(name, value, jwt, type)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Every rule PrintScript supports for the type, with its kind and default. */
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
        return ResponseEntity.ok(ruleService.getRulesForUser(jwt, type));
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
        return ResponseEntity.ok(ruleService.formatSnippet(snippetId, jwt));
    }

    @GetMapping("/lint")
    public ResponseEntity<ValidationResult> analyzeSnippet(
            @RequestParam UUID snippetId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(ruleService.analyzeSnippet(snippetId, jwt));
    }

    @GetMapping("/validate")
    public ResponseEntity<ValidationResult> validateSnippet(
            @RequestParam UUID snippetId, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(ruleService.convertToSimpleSnippetRunAndValidate(snippetId, jwt));
    }
}
