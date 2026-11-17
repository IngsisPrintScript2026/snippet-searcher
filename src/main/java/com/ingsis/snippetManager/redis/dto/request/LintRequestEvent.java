package com.ingsis.snippetManager.redis.dto.request;

import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.LintSupportedRules;
import java.util.UUID;

/** eventId: id of the outbox row, used by the engine to deduplicate. */
public record LintRequestEvent(
        UUID eventId,
        String ownerId,
        UUID snippetId,
        SupportedLanguage language,
        LintSupportedRules supportedRules,
        String version) {}
