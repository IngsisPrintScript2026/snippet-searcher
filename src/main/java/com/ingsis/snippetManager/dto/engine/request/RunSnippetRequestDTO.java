package com.ingsis.snippetManager.dto.engine.request;

import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record RunSnippetRequestDTO(
        UUID snippetId,
        SupportedLanguage language,
        List<String> inputs,
        String version,
        Map<String, String> envs) {}
