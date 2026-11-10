package com.ingsis.snippetManager.parserversion;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Parser version the snippets of a language were last validated against. */
@Entity
public class ParserVersionState {

    @Id
    private String language;

    private String version;

    public ParserVersionState() {
    }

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
