package com.ingsis.snippetManager.dto.event.request;

import com.ingsis.snippetManager.dto.engine.response.LintSupportedRules;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.UUID;

public record LintRequestEvent(
        UUID eventId,
        String ownerId,
        UUID snippetId,
        SupportedLanguage language,
        LintSupportedRules supportedRules,
        String version) {}
