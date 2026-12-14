package com.ingsis.snippetManager.dto.event.result;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.List;
import java.util.UUID;

public record LintResultEvent(
        UUID eventId,
        String userId,
        UUID snippetId,
        SnippetStatus status,
        List<String> violations) {}
