package com.ingsis.snippetManager.snippet.dto;

import com.ingsis.snippetManager.intermediate.engine.supportedRules.FormatterSupportedRules;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.LintSupportedRules;
import com.ingsis.snippetManager.intermediate.rules.model.Rule;
import com.ingsis.snippetManager.intermediate.rules.model.RuleCatalog;
import com.ingsis.snippetManager.intermediate.rules.model.RuleDefinition;
import com.ingsis.snippetManager.intermediate.rules.model.RuleKind;
import com.ingsis.snippetManager.intermediate.rules.model.RuleType;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.RequestFileDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.RequestSnippetDTO;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class Converter {

    public Snippet convertToSnippet(RequestSnippetDTO snippetDTO) {
        return new Snippet(
                UUID.randomUUID(),
                snippetDTO.name(),
                snippetDTO.description(),
                snippetDTO.language(),
                snippetDTO.version());
    }

    public Snippet convertFileToSnippet(RequestFileDTO fileDTO) {
        return new Snippet(
                UUID.randomUUID(),
                fileDTO.name(),
                fileDTO.description(),
                fileDTO.language(),
                fileDTO.version());
    }

    public FormatterSupportedRules convertToFormatterRules(List<Rule> rules) {
        return new FormatterSupportedRules(toPrintScriptConfig(rules, RuleType.FORMATTING));
    }

    public LintSupportedRules convertToLintRules(List<Rule> rules) {
        return new LintSupportedRules(toPrintScriptConfig(rules, RuleType.LINT));
    }

    /**
     * The user's active rules as PrintScript config (key -> typed value). A rule whose value does
     * not fit its kind is left out instead of breaking the run.
     */
    static Map<String, Object> toPrintScriptConfig(List<Rule> rules, RuleType type) {
        Map<String, Object> config = new LinkedHashMap<>();
        for (Rule rule : rules) {
            if (rule.getType() != type || !rule.isActive()) {
                continue;
            }
            Optional<RuleDefinition> definition = RuleCatalog.find(type, rule.getName());
            RuleKind kind =
                    definition
                            .map(RuleDefinition::kind)
                            .orElseGet(() -> RuleCatalog.inferKind(rule.getValue()));
            List<String> options = definition.map(RuleDefinition::options).orElse(List.of());
            RuleCatalog.parse(kind, options, rule.getValue())
                    .ifPresent(value -> config.put(rule.getName(), value));
        }
        return config;
    }
}
