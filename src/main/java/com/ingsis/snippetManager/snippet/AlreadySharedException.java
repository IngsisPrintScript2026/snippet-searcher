package com.ingsis.snippetManager.snippet;

/** US #7: the snippet is shared once per user; that user already has access to it. */
public class AlreadySharedException extends RuntimeException {

    public AlreadySharedException() {
        super("That user already has access to this snippet");
    }
}
