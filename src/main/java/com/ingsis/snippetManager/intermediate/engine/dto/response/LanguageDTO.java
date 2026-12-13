package com.ingsis.snippetManager.intermediate.engine.dto.response;

import java.util.List;

/** A language the engine can run, with the versions a snippet can be written in. */
public record LanguageDTO(
        String language,
        String name,
        String extension,
        List<String> versions,
        String defaultVersion) {}
