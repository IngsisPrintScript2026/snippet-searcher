package com.ingsis.snippetManager.messaging.producer;

import com.ingsis.snippetManager.model.outbox.OutboxType;

public interface OutboxPublisher {

    void publish(OutboxType type, String payload);
}
