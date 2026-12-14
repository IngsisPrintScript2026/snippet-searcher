package com.ingsis.snippetManager.messaging.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.dto.event.ParserVersionEvent;
import com.ingsis.snippetManager.service.parser.ParserRevalidationService;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.austral.ingsis.redis.RedisStreamConsumer;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamReceiver;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class ParserVersionConsumer extends RedisStreamConsumer<String> {

    private static final Logger logger = LoggerFactory.getLogger(ParserVersionConsumer.class);

    private final ObjectMapper objectMapper;
    private final ParserRevalidationService revalidation;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public ParserVersionConsumer(
            @Value("${redis.streams.parserVersion}") String streamName,
            @Value("${redis.groups.parserVersion}") String groupName,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            ParserRevalidationService revalidation) {
        super(streamName, groupName, redisTemplate);
        this.objectMapper = objectMapper;
        this.revalidation = revalidation;
        createGroupFromStart(redisTemplate, streamName, groupName);
    }

    static void createGroupFromStart(StringRedisTemplate redis, String stream, String group) {
        try {
            redis.opsForStream().createGroup(stream, ReadOffset.from("0-0"), group);
        } catch (RuntimeException e) {
            logger.debug("Group {} of {} already exists: {}", group, stream, e.getMessage());
        }
    }

    @Override
    public void onMessage(@NotNull ObjectRecord<String, String> record) {
        executor.submit(() -> handle(record));
    }

    void handle(ObjectRecord<String, String> record) {
        try {
            ParserVersionEvent event =
                    objectMapper.readValue(record.getValue(), ParserVersionEvent.class);
            logger.info("Parser of {} published: version {}", event.language(), event.version());
            revalidation.revalidateIfChanged(event.language(), event.version());
        } catch (Exception e) {
            logger.warn("Ignoring parser version message {}: {}", record.getId(), e.getMessage());
        }
    }

    @Override
    public @NotNull StreamReceiver.StreamReceiverOptions<String, ObjectRecord<String, String>>
            options() {
        return StreamReceiver.StreamReceiverOptions.builder()
                .pollTimeout(Duration.ofSeconds(10))
                .targetType(String.class)
                .build();
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}
