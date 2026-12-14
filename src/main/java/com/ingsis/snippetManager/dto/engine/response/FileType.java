package com.ingsis.snippetManager.dto.engine.response;

public record FileType(String language, String extension) {

    public FileType(String language, String extension) {
        this.language = language;
        this.extension = extension;
    }
}
