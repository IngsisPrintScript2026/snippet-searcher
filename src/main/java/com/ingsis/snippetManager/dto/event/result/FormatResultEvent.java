package com.ingsis.snippetManager.dto.event.result;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.UUID;

public record FormatResultEvent(
        UUID eventId, String userId, UUID snippetId, SnippetStatus status) {}
