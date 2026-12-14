package com.ingsis.snippetManager.dto.rule;

import com.ingsis.snippetManager.model.rule.RuleKind;
import com.ingsis.snippetManager.model.rule.RuleType;
import java.util.List;
import java.util.UUID;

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
