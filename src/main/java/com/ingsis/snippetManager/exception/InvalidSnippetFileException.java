package com.ingsis.snippetManager.exception;

/** The uploaded file cannot be a snippet: empty, not text, or of another language. */
public class InvalidSnippetFileException extends RuntimeException {

    public InvalidSnippetFileException(String message) {
        super(message);
    }
}
