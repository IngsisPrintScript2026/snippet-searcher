package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import java.util.Map;
import java.util.UUID;

/** Body sent to the engine (POST /run/interactive). */
public record StartInteractiveRequest(UUID snippetId, SupportedLanguage language, String version,
        Map<String, String> envs) {
}
