package com.ingsis.snippetManager.exception;

public class AlreadySharedException extends RuntimeException {

    public AlreadySharedException() {
        super("That user already has access to this snippet");
    }
}
