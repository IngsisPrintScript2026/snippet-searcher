package com.ingsis.snippetManager.dto.event.request;

import com.ingsis.snippetManager.dto.engine.response.FormatterSupportedRules;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.UUID;

public record FormatRequestEvent(
        UUID eventId,
        String ownerId,
        UUID snippetId,
        UUID formatId,
        SupportedLanguage language,
        String version,
        FormatterSupportedRules rules) {}
