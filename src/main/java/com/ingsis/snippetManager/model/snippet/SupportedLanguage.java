package com.ingsis.snippetManager.model.snippet;

import com.ingsis.snippetManager.dto.engine.response.FileType;

public enum SupportedLanguage {
    PRINTSCRIPT(new FileType("PrintScript", "pisp")),
    JAVASCRIPT(new FileType("JavaScript", "js"));

    private final FileType extensionType;

    SupportedLanguage(FileType extension) {
        this.extensionType = extension;
    }

    public FileType getFileType() {
        return extensionType;
    }
}
