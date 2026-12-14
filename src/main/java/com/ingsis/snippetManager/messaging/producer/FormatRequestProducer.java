package com.ingsis.snippetManager.messaging.producer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class FormatRequestProducer {

    private static final Logger logger = LoggerFactory.getLogger(FormatRequestProducer.class);

    private final StringRedisTemplate redisTemplate;
    private final String streamName;

    public FormatRequestProducer(
            StringRedisTemplate redisTemplate,
            @Value("${redis.streams.formatRequest}") String streamName) {
        this.redisTemplate = redisTemplate;
        this.streamName = streamName;
    }

    public void publish(String payload) {
        redisTemplate
                .opsForStream()
                .add(StreamRecords.newRecord().ofObject(payload).withStreamKey(streamName));
        logger.info("Published FormatRequestEvent to {}", streamName);
    }
}
