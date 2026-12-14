package com.ingsis.snippetManager.model.rule;

import java.util.List;

public record RuleDefinition(
        String name,
        RuleType type,
        RuleKind kind,
        String defaultValue,
        List<String> options,
        String description,
        String legacyName) {

    public RuleDefinition {
        options = options == null ? List.of() : List.copyOf(options);
    }
}
