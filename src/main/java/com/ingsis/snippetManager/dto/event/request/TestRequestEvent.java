package com.ingsis.snippetManager.dto.event.request;

import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record TestRequestEvent(
        String ownerId,
        UUID testId,
        UUID snippetId,
        SupportedLanguage language,
        String version,
        List<String> inputs,
        List<String> expectedOutputs,
        Map<String, String> envs) {}
