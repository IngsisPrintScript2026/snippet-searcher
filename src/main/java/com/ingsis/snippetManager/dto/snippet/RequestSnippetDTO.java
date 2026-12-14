package com.ingsis.snippetManager.dto.snippet;

public record RequestSnippetDTO(
        String name, String description, String language, String version, String content) {}
