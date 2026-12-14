package com.ingsis.snippetManager.dto.event.result;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.UUID;

public record TestResultEvent(String userId, UUID testId, UUID snippetId, SnippetStatus status) {}
