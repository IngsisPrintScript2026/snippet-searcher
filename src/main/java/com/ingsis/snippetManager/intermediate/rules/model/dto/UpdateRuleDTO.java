package com.ingsis.snippetManager.intermediate.rules.model.dto;

import java.util.UUID;

/** active null = leave it as it is (older clients only send the value). */
public record UpdateRuleDTO(UUID ruleId, String value, Boolean active) {
}
