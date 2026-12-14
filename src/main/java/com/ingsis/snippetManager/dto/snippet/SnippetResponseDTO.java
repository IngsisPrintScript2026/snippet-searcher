package com.ingsis.snippetManager.dto.snippet;

import java.util.UUID;

public record SnippetResponseDTO(
        UUID id,
        String name,
        String language,
        String version,
        String user,
        String content,
        String status,
        String error) {}
