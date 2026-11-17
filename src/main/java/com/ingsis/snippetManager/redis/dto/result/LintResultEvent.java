package com.ingsis.snippetManager.redis.dto.result;

import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import java.util.List;
import java.util.UUID;

/**
 * violations: one message per broken lint rule (empty when PASSED; null for events published by an
 * older engine). eventId: the request this result answers (null for an older engine).
 */
public record LintResultEvent(
        UUID eventId,
        String userId,
        UUID snippetId,
        SnippetStatus status,
        List<String> violations) {}
