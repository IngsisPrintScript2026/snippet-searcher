package com.ingsis.snippetManager.messaging.consumer;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.service.parser.ParserRevalidationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;

class ParserVersionConsumerTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final ParserRevalidationService revalidation = mock(ParserRevalidationService.class);
    private final ParserVersionConsumer consumer =
            new ParserVersionConsumer("pv", "g", redis, new ObjectMapper(), revalidation);

    private static ObjectRecord<String, String> message(String json) {
        return StreamRecords.newRecord().in("pv").withId(RecordId.of("1-0")).ofObject(json);
    }

    @AfterEach
    void stop() {
        consumer.shutdown();
    }

    @Test
    void createsItsGroupFromTheStartOfTheStream() {
        verify(redis.opsForStream()).createGroup("pv", ReadOffset.from("0-0"), "g");
    }

    @Test
    void anExistingGroupIsNotAnError() {
        when(redis.opsForStream().createGroup(anyString(), any(ReadOffset.class), anyString()))
                .thenThrow(new IllegalStateException("BUSYGROUP"));

        ParserVersionConsumer.createGroupFromStart(redis, "pv", "g");
    }

    @Test
    void aPublishedVersionRevalidatesTheSnippets() {
        consumer.onMessage(message("{\"language\":\"printscript\",\"version\":\"1.3.0\"}"));

        verify(revalidation, timeout(2000)).revalidateIfChanged("printscript", "1.3.0");
    }

    @Test
    void anUnreadableMessageIsSkipped() {
        consumer.handle(message("no es json"));

        verify(revalidation, never()).revalidateIfChanged(any(), any());
        assertNotNull(consumer.options());
    }
}
