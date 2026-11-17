package com.ingsis.snippetManager.snippet.dto;

import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import java.util.List;
import java.util.UUID;

/**
 * US #6: name, description, language and content, plus the result of the last lint and the rules it
 * broke.
 */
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
