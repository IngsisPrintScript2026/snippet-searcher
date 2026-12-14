package com.ingsis.snippetManager.messaging;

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
import com.ingsis.snippetManager.dto.event.request.TestRequestEvent;
import com.ingsis.snippetManager.dto.event.result.FormatResultEvent;
import com.ingsis.snippetManager.dto.event.result.LintResultEvent;
import com.ingsis.snippetManager.dto.event.result.TestResultEvent;
import com.ingsis.snippetManager.messaging.consumer.FormatResultConsumer;
import com.ingsis.snippetManager.messaging.consumer.LintResultConsumer;
import com.ingsis.snippetManager.messaging.consumer.TestResultConsumer;
import com.ingsis.snippetManager.messaging.producer.FormatRequestProducer;
import com.ingsis.snippetManager.messaging.producer.LintRequestProducer;
import com.ingsis.snippetManager.messaging.producer.OutboxDispatcher;
import com.ingsis.snippetManager.messaging.producer.TestRequestProducer;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.scheduler.OutboxRelay;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import com.ingsis.snippetManager.service.test.TestResultHandlerService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.connection.stream.Record;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisMessagingTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final ObjectMapper mapper = new ObjectMapper();
    private final SnippetRepository snippets = mock(SnippetRepository.class);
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
        OutboxDispatcher publisher =
                new OutboxDispatcher(
                        new LintRequestProducer(redis, "lq"),
                        new FormatRequestProducer(redis, "fq"));
        publisher.publish(OutboxType.LINT, "{\"lint\":1}");
        publisher.publish(OutboxType.FORMAT, "{\"format\":1}");
        ArgumentCaptor<Record<String, ?>> sent = ArgumentCaptor.forClass(Record.class);
        verify(redis.opsForStream(), org.mockito.Mockito.times(3)).add(sent.capture());
        assertEquals("tq", sent.getAllValues().get(0).getStream());
        assertEquals("lq", sent.getAllValues().get(1).getStream());
        assertEquals("{\"lint\":1}", ((ObjectRecord<?, ?>) sent.getAllValues().get(1)).getValue());
        assertEquals("fq", sent.getAllValues().get(2).getStream());
        assertEquals(
                "{\"format\":1}", ((ObjectRecord<?, ?>) sent.getAllValues().get(2)).getValue());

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
