package com.ingsis.snippetManager.dto.snippet;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.UUID;

public record SnippetListItemDTO(
        UUID id,
        String name,
        String language,
        String version,
        String author,
        SnippetStatus status,
        String content) {}
