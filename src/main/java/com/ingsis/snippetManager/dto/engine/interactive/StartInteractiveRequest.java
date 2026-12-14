package com.ingsis.snippetManager.dto.engine.interactive;

import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
