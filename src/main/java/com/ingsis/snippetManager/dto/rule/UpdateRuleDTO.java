package com.ingsis.snippetManager.dto.rule;

import java.util.UUID;

public record UpdateRuleDTO(UUID ruleId, String value, Boolean active) {}
