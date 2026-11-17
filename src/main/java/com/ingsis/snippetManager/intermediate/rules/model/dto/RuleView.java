package com.ingsis.snippetManager.intermediate.rules.model.dto;

import com.ingsis.snippetManager.intermediate.rules.model.RuleKind;
import com.ingsis.snippetManager.intermediate.rules.model.RuleType;
import java.util.List;
import java.util.UUID;

/**
 * A user's rule as the UI shows it: custom = added by the user (not in the catalog), so it can be
 * deleted.
 */
public record RuleView(
        UUID id,
        String name,
        String value,
        boolean active,
        RuleType type,
        RuleKind kind,
        List<String> options,
        String description,
        boolean custom) {}
