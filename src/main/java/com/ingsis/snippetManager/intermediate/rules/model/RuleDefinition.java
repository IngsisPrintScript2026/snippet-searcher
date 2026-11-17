package com.ingsis.snippetManager.intermediate.rules.model;

import java.util.List;

/**
 * A rule PrintScript understands. name is PrintScript's config key; legacyName is the name the
 * platform used before the catalog (null if none).
 */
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
