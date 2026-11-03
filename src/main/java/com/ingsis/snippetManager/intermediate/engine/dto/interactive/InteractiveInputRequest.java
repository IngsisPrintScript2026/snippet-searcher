package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

/**
 * index: 0-based position of the input; lets the engine ignore retried
 * duplicates.
 */
public record InteractiveInputRequest(String value, Long index) {
}
