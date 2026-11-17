package com.ingsis.snippetManager.redis.dto.result;

import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import java.util.UUID;

/** eventId: the request this result answers (null for an older engine). */
public record FormatResultEvent(
        UUID eventId, String userId, UUID snippetId, SnippetStatus status) {}
