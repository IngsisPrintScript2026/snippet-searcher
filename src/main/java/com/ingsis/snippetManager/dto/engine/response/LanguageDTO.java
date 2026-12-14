package com.ingsis.snippetManager.dto.engine.response;

import java.util.List;

public record LanguageDTO(
        String language,
        String name,
        String extension,
        List<String> versions,
        String defaultVersion) {}
