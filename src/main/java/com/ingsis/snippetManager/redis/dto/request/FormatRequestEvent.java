package com.ingsis.snippetManager.redis.dto.request;

import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.FormatterSupportedRules;
import java.util.UUID;

/** eventId: id of the outbox row, used by the engine to deduplicate. */
public record FormatRequestEvent(
        UUID eventId,
        String ownerId,
        UUID snippetId,
        UUID formatId,
        SupportedLanguage language,
        String version,
        FormatterSupportedRules rules) {}
