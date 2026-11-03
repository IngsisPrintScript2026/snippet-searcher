package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

import java.util.Map;

/** Body from the UI: environment variables readEnv will see. */
public record InteractiveStartDTO(Map<String, String> envs) {
}
