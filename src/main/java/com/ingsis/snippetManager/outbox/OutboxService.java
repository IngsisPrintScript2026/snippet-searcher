package com.ingsis.snippetManager.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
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

/**
 * Transactional outbox for the automatic lint and format (US #12 and #15).
 *
 * <p>The request is stored first (in the caller's transaction); a relay publishes it afterwards. If
 * Redis or the engine are down, or the result never comes back, the row is still here and is sent
 * again, so the batch resumes where it stopped. A snippet that keeps failing is given up after
 * {@code maxAttempts} and skipped.
 */
@Service
public class OutboxService {

    private static final Logger logger = LoggerFactory.getLogger(OutboxService.class);
    static final String GAVE_UP = "No result from the engine after %d attempts";

    private final OutboxRepository repository;
    private final OutboxPublisher publisher;
    private final SnippetRepo snippetRepo;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int maxAttempts;
    private final Duration retryAfter;

    @Autowired
    public OutboxService(
            OutboxRepository repository,
            OutboxPublisher publisher,
            SnippetRepo snippetRepo,
            ObjectMapper objectMapper,
            @Value("${outbox.max-attempts:5}") int maxAttempts,
            @Value("${outbox.retry-after-seconds:60}") long retryAfterSeconds) {
        this(
                repository,
                publisher,
                snippetRepo,
                objectMapper,
                Clock.systemUTC(),
                maxAttempts,
                Duration.ofSeconds(retryAfterSeconds));
    }

    OutboxService(
            OutboxRepository repository,
            OutboxPublisher publisher,
            SnippetRepo snippetRepo,
            ObjectMapper objectMapper,
            Clock clock,
            int maxAttempts,
            Duration retryAfter) {
        this.repository = repository;
        this.publisher = publisher;
        this.snippetRepo = snippetRepo;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.retryAfter = retryAfter;
    }

    /**
     * Stores a request for the engine. {@code eventFactory} receives the event id and builds the
     * event that will be published.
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
        return eventId;
    }

    /**
     * Called when a result arrives. Returns whether the result must be applied: false for a
     * duplicate or for a request replaced by a newer one.
     */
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

    /**
     * One pass of the relay: publishes what is pending and sends again what was published but never
     * answered.
     */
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

    /** A failure with one event never stops the rest of the batch. */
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
        snippetRepo.findById(event.getSnippetId()).ifPresent(s -> markFailed(s, event, reason));
    }

    private void markFailed(Snippet snippet, OutboxEvent event, String reason) {
        if (event.getType() == OutboxType.LINT) {
            snippet.setLintStatus(SnippetStatus.FAILED);
            snippet.setLintViolations(List.of(reason));
        } else {
            snippet.setFormatStatus(SnippetStatus.FAILED);
        }
        snippetRepo.save(snippet);
    }
}
