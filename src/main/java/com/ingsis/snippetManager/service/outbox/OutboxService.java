package com.ingsis.snippetManager.service.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.messaging.producer.OutboxPublisher;
import com.ingsis.snippetManager.model.outbox.OutboxEvent;
import com.ingsis.snippetManager.model.outbox.OutboxStatus;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.repository.outbox.OutboxRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {

    private static final Logger logger = LoggerFactory.getLogger(OutboxService.class);
    static final String GAVE_UP = "No result from the engine after %d attempts";

    private final OutboxRepository repository;
    private final OutboxPublisher publisher;
    private final SnippetRepository snippetRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int maxAttempts;
    private final Duration retryAfter;

    @Autowired
    public OutboxService(
            OutboxRepository repository,
            OutboxPublisher publisher,
            SnippetRepository snippetRepository,
            ObjectMapper objectMapper,
            @Value("${outbox.max-attempts:5}") int maxAttempts,
            @Value("${outbox.retry-after-seconds:60}") long retryAfterSeconds) {
        this(
                repository,
                publisher,
                snippetRepository,
                objectMapper,
                Clock.systemUTC(),
                maxAttempts,
                Duration.ofSeconds(retryAfterSeconds));
    }

    OutboxService(
            OutboxRepository repository,
            OutboxPublisher publisher,
            SnippetRepository snippetRepository,
            ObjectMapper objectMapper,
            Clock clock,
            int maxAttempts,
            Duration retryAfter) {
        this.repository = repository;
        this.publisher = publisher;
        this.snippetRepository = snippetRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.retryAfter = retryAfter;
    }

    /**
     * Stores the request to send it to the engine and marks the snippet PENDING for that job, in
     * the same transaction: the snippet is PENDING exactly while there is a request on its way.
     */
    @Transactional
    public UUID enqueue(
            OutboxType type, UUID snippetId, String ownerId, Function<UUID, Object> eventFactory) {
        UUID eventId = UUID.randomUUID();
        String payload;
        try {
            payload = objectMapper.writeValueAsString(eventFactory.apply(eventId));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "Could not serialize " + type + " request for snippet " + snippetId, e);
        }
        repository.supersedeUnfinished(snippetId, type);
        repository.save(
                new OutboxEvent(eventId, type, snippetId, ownerId, payload, clock.instant()));
        snippetRepository.findById(snippetId).ifPresent(snippet -> markPending(snippet, type));
        return eventId;
    }

    private void markPending(Snippet snippet, OutboxType type) {
        if (type == OutboxType.LINT) {
            snippet.setLintStatus(SnippetStatus.PENDING);
            snippet.setLintViolations(List.of());
        } else {
            snippet.setFormatStatus(SnippetStatus.PENDING);
        }
        snippetRepository.save(snippet);
    }

    @Transactional
    public boolean complete(UUID eventId) {
        if (eventId == null) {
            return true;
        }
        Optional<OutboxEvent> found = repository.findById(eventId);
        if (found.isEmpty()) {
            return true;
        }
        OutboxEvent event = found.get();
        if (event.getStatus() == OutboxStatus.DONE
                || event.getStatus() == OutboxStatus.SUPERSEDED) {
            return false;
        }
        event.markDone();
        repository.save(event);
        return true;
    }

    public void relay() {
        Instant now = clock.instant();
        for (OutboxEvent event :
                repository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING)) {
            send(event, now);
        }
        List<OutboxEvent> unanswered =
                repository.findTop50ByStatusAndLastAttemptAtBeforeOrderByLastAttemptAtAsc(
                        OutboxStatus.SENT, now.minus(retryAfter));
        for (OutboxEvent event : unanswered) {
            send(event, now);
        }
    }

    private void send(OutboxEvent event, Instant now) {
        try {
            if (event.getAttempts() >= maxAttempts) {
                giveUp(event);
                return;
            }
            publish(event, now);
            repository.save(event);
        } catch (RuntimeException e) {
            logger.error(
                    "Outbox: error handling request {} for Snippet({})",
                    event.getId(),
                    event.getSnippetId(),
                    e);
        }
    }

    private void publish(OutboxEvent event, Instant now) {
        try {
            publisher.publish(event.getType(), event.getPayload());
            event.markSent(now);
        } catch (RuntimeException e) {
            logger.warn(
                    "Outbox: could not publish {} request {} for Snippet({}): {}",
                    event.getType(),
                    event.getId(),
                    event.getSnippetId(),
                    e.getMessage());
            event.markPublishFailed(now, e.getMessage());
        }
    }

    private void giveUp(OutboxEvent event) {
        String reason = String.format(GAVE_UP, event.getAttempts());
        logger.error(
                "Outbox: giving up {} request {} for Snippet({}): {}",
                event.getType(),
                event.getId(),
                event.getSnippetId(),
                reason);
        event.markFailed(reason);
        repository.save(event);
        snippetRepository
                .findById(event.getSnippetId())
                .ifPresent(s -> markFailed(s, event, reason));
    }

    private void markFailed(Snippet snippet, OutboxEvent event, String reason) {
        if (event.getType() == OutboxType.LINT) {
            snippet.setLintStatus(SnippetStatus.FAILED);
            snippet.setLintViolations(List.of(reason));
        } else {
            snippet.setFormatStatus(SnippetStatus.FAILED);
        }
        snippetRepository.save(snippet);
    }
}
