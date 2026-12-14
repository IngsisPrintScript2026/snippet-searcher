package com.ingsis.snippetManager.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.dto.event.result.LintResultEvent;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.austral.ingsis.redis.RedisStreamConsumer;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamReceiver;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class LintResultConsumer extends RedisStreamConsumer<String> {

    private static final Logger logger = LoggerFactory.getLogger(LintResultConsumer.class);
    private final ObjectMapper objectMapper;
    private final SnippetRepository snippetRepository;
    private final OutboxService outboxService;
    private final ExecutorService executor = Executors.newFixedThreadPool(10);

    public LintResultConsumer(
            @Value("${redis.streams.lintResult}") String streamName,
            @Value("${redis.groups.lint}") String groupName,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            SnippetRepository snippetRepository,
            OutboxService outboxService) {
        super(streamName, groupName, redisTemplate);
        this.objectMapper = objectMapper;
        this.snippetRepository = snippetRepository;
        this.outboxService = outboxService;
    }

    @Override
    public void onMessage(@NotNull ObjectRecord<String, String> record) {
        executor.submit(() -> handle(record));
    }

    void handle(ObjectRecord<String, String> record) {
        try {
            LintResultEvent event =
                    objectMapper.readValue(record.getValue(), LintResultEvent.class);
            logger.info(
                    "Received LintResultEvent for Snippet({}) - Status: {}",
                    event.snippetId(),
                    event.status());
            if (isStale(event.eventId(), event.snippetId())) {
                return;
            }
            snippetRepository
                    .findById(event.snippetId())
                    .ifPresent(snippet -> apply(snippet, event));
        } catch (Exception e) {
            logger.error("Error processing LintResultEvent: {}", e.getMessage(), e);
        }
    }

    private boolean isStale(UUID eventId, UUID snippetId) {
        if (outboxService.complete(eventId)) {
            return false;
        }
        logger.info("Ignoring stale LintResultEvent {} for Snippet({})", eventId, snippetId);
        return true;
    }

    private void apply(Snippet snippet, LintResultEvent event) {
        snippet.setLintStatus(event.status());
        snippet.setLintViolations(event.violations());
        snippetRepository.save(snippet);
    }

    @Override
    public @NotNull StreamReceiver.StreamReceiverOptions<String, ObjectRecord<String, String>>
            options() {
        return StreamReceiver.StreamReceiverOptions.builder()
                .pollTimeout(java.time.Duration.ofSeconds(10))
                .targetType(String.class)
                .build();
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}
