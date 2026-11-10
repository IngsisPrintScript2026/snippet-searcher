package com.ingsis.snippetManager.outbox;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the outbox relay periodically. */
@Configuration
@EnableScheduling
@Profile("!test")
public class OutboxRelay {

    private final OutboxService outboxService;

    public OutboxRelay(OutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @Scheduled(fixedDelayString = "${outbox.relay-delay-ms:2000}")
    public void run() {
        outboxService.relay();
    }
}
