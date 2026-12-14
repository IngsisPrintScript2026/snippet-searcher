package com.ingsis.snippetManager.dto.snippet;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.List;
import java.util.UUID;

public record SnippetDetailDTO(
        UUID id,
        String name,
        String description,
        String language,
        String version,
        String owner,
        String content,
        SnippetStatus lintStatus,
        List<String> lintViolations) {}
