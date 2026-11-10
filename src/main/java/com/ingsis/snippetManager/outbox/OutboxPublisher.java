package com.ingsis.snippetManager.outbox;

/** Sends a stored request to the engine. Must throw if it could not be sent. */
public interface OutboxPublisher {

    void publish(OutboxType type, String payload);
}
