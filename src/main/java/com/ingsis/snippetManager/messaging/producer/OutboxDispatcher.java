package com.ingsis.snippetManager.messaging.producer;

import com.ingsis.snippetManager.model.outbox.OutboxType;
import org.springframework.stereotype.Component;

@Component
public class OutboxDispatcher implements OutboxPublisher {

    private final LintRequestProducer lintProducer;
    private final FormatRequestProducer formatProducer;

    public OutboxDispatcher(
            LintRequestProducer lintProducer, FormatRequestProducer formatProducer) {
        this.lintProducer = lintProducer;
        this.formatProducer = formatProducer;
    }

    @Override
    public void publish(OutboxType type, String payload) {
        switch (type) {
            case LINT -> lintProducer.publish(payload);
            case FORMAT -> formatProducer.publish(payload);
        }
    }
}
