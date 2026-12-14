package com.ingsis.snippetManager.model.parser;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class ParserVersionState {

    @Id private String language;

    private String version;

    public ParserVersionState() {}

    public ParserVersionState(String language, String version) {
        this.language = language;
        this.version = version;
    }

    public String getLanguage() {
        return language;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }
}
