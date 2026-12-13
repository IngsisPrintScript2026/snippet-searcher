package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Body sent to the engine (POST /run/interactive). inputs: null for an interactive run (US #10);
 * the test's inputs for a streamed test run (US #9), answered without waiting for the user.
 */
public record StartInteractiveRequest(
        UUID snippetId,
        SupportedLanguage language,
        String version,
        Map<String, String> envs,
        List<String> inputs) {

    public StartInteractiveRequest(
            UUID snippetId, SupportedLanguage language, String version, Map<String, String> envs) {
        this(snippetId, language, version, envs, null);
    }
}
