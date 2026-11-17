package com.ingsis.snippetManager.redis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.outbox.OutboxRelay;
import com.ingsis.snippetManager.outbox.OutboxService;
import com.ingsis.snippetManager.outbox.OutboxType;
import com.ingsis.snippetManager.outbox.RedisOutboxPublisher;
import com.ingsis.snippetManager.redis.config.TestResultHandlerService;
import com.ingsis.snippetManager.redis.dto.request.TestRequestEvent;
import com.ingsis.snippetManager.redis.dto.result.FormatResultEvent;
import com.ingsis.snippetManager.redis.dto.result.LintResultEvent;
import com.ingsis.snippetManager.redis.dto.result.TestResultEvent;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.redis.requestProducer.TestRequestProducer;
import com.ingsis.snippetManager.redis.resultConsumer.FormatResultConsumer;
import com.ingsis.snippetManager.redis.resultConsumer.LintResultConsumer;
import com.ingsis.snippetManager.redis.resultConsumer.TestResultConsumer;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.connection.stream.Record;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;

/** US #12, #15 and #16: requests go out through Redis and their results come back. */
class RedisMessagingTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final ObjectMapper mapper = new ObjectMapper();
    private final SnippetRepo snippets = mock(SnippetRepo.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
    private final UUID eventId = UUID.randomUUID();

    private static ObjectRecord<String, String> message(String json) {
        return StreamRecords.newRecord().in("s").withId(RecordId.of("1-0")).ofObject(json);
    }

    @Test
    void lintAndFormatResultsUpdateTheSnippetUnlessStale() throws Exception {
        when(snippets.findById(any())).thenReturn(Optional.of(snippet));
        when(outbox.complete(eventId)).thenReturn(true);
        LintResultConsumer lint =
                new LintResultConsumer("lr", "g", redis, mapper, snippets, outbox);
        FormatResultConsumer format =
                new FormatResultConsumer("fr", "g", redis, mapper, snippets, outbox);

        lint.onMessage(
                message(
                        mapper.writeValueAsString(
                                new LintResultEvent(
                                        eventId,
                                        "ana",
                                        snippet.getId(),
                                        SnippetStatus.FAILED,
                                        List.of("my_var")))));
        format.onMessage(
                message(
                        mapper.writeValueAsString(
                                new FormatResultEvent(
                                        eventId, "ana", snippet.getId(), SnippetStatus.PASSED))));
        verify(snippets, timeout(2000).times(2)).save(snippet);
        assertEquals(List.of("my_var"), snippet.getLintViolations());

        UUID stale = UUID.randomUUID();
        lint.onMessage(
                message(
                        mapper.writeValueAsString(
                                new LintResultEvent(
                                        stale,
                                        "ana",
                                        snippet.getId(),
                                        SnippetStatus.PASSED,
                                        List.of()))));
        format.onMessage(
                message(
                        mapper.writeValueAsString(
                                new FormatResultEvent(
                                        stale, "ana", snippet.getId(), SnippetStatus.FAILED))));
        lint.onMessage(message("no es json"));
        format.onMessage(message("no es json"));
        verify(outbox, timeout(2000).times(2)).complete(stale);
        assertNotNull(lint.options());
        assertNotNull(format.options());
        lint.shutdown();
        format.shutdown();
    }

    @Test
    void testResultsGoToTheirHandler() throws Exception {
        TestResultHandlerService handler = mock(TestResultHandlerService.class);
        TestResultConsumer consumer = new TestResultConsumer("tr", "g", redis, mapper, handler);
        TestResultEvent event =
                new TestResultEvent(
                        "ana", UUID.randomUUID(), snippet.getId(), SnippetStatus.PASSED);
        consumer.onMessage(message(mapper.writeValueAsString(event)));
        consumer.onMessage(message("no es json"));
        verify(handler, timeout(2000)).handle(event);
        assertNotNull(consumer.options());
        consumer.shutdown();
    }

    @Test
    void requestsArePublishedOnTheirStreams() throws Exception {
        TestRequestEvent test =
                new TestRequestEvent(
                        "ana",
                        UUID.randomUUID(),
                        snippet.getId(),
                        SupportedLanguage.PRINTSCRIPT,
                        "1.0",
                        List.of(),
                        List.of(),
                        Map.of());
        new TestRequestProducer("tq", redis, mapper).publish(test);
        RedisOutboxPublisher publisher = new RedisOutboxPublisher(redis, "lq", "fq");
        publisher.publish(OutboxType.LINT, "{}");
        publisher.publish(OutboxType.FORMAT, "{}");
        verify(redis.opsForStream(), org.mockito.Mockito.times(3)).add(any(Record.class));

        ObjectMapper broken = mock(ObjectMapper.class);
        when(broken.writeValueAsString(any())).thenThrow(new JsonProcessingException("x") {});
        new TestRequestProducer("tq", redis, broken).publish(test);
        verify(redis.opsForStream(), org.mockito.Mockito.times(3)).add(any(Record.class));
    }

    @Test
    void theRelayRunsTheOutbox() {
        new OutboxRelay(outbox).run();
        verify(outbox).relay();
        verify(outbox, never()).complete(any());
    }
}
