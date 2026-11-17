package com.ingsis.snippetManager.outbox;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes to the request stream of each job type. Redis errors propagate so the relay keeps the
 * row and retries.
 */
@Component
public class RedisOutboxPublisher implements OutboxPublisher {

    private final StringRedisTemplate redisTemplate;
    private final String lintStream;
    private final String formatStream;

    public RedisOutboxPublisher(
            StringRedisTemplate redisTemplate,
            @Value("${redis.streams.lintRequest}") String lintStream,
            @Value("${redis.streams.formatRequest}") String formatStream) {
        this.redisTemplate = redisTemplate;
        this.lintStream = lintStream;
        this.formatStream = formatStream;
    }

    @Override
    public void publish(OutboxType type, String payload) {
        String stream = type == OutboxType.LINT ? lintStream : formatStream;
        redisTemplate
                .opsForStream()
                .add(StreamRecords.newRecord().ofObject(payload).withStreamKey(stream));
    }
}
