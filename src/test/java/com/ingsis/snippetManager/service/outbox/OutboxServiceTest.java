package com.ingsis.snippetManager.service.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-10T12:00:00Z");
    private static final int MAX_ATTEMPTS = 3;
    private static final Duration RETRY_AFTER = Duration.ofSeconds(60);

    private final OutboxRepository repository = mock(OutboxRepository.class);
    private final OutboxPublisher publisher = mock(OutboxPublisher.class);
    private final SnippetRepository snippetRepository = mock(SnippetRepository.class);
    private final OutboxService service =
            new OutboxService(
                    repository,
                    publisher,
                    snippetRepository,
                    new ObjectMapper(),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    MAX_ATTEMPTS,
                    RETRY_AFTER);

    private final UUID snippetId = UUID.randomUUID();

    private OutboxEvent pending() {
        return new OutboxEvent(UUID.randomUUID(), OutboxType.LINT, snippetId, "user-1", "{}", NOW);
    }

    private void pendingRows(OutboxEvent... events) {
        when(repository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING))
                .thenReturn(List.of(events));
    }

    private void unansweredRows(OutboxEvent... events) {
        when(repository.findTop50ByStatusAndLastAttemptAtBeforeOrderByLastAttemptAtAsc(
                        OutboxStatus.SENT, NOW.minus(RETRY_AFTER)))
                .thenReturn(List.of(events));
    }

    @Test
    void enqueueStoresTheRequestWithItsEventIdAndReplacesUnfinishedOnes() {
        UUID eventId =
                service.enqueue(
                        OutboxType.LINT,
                        snippetId,
                        "user-1",
                        id -> Map.of("eventId", id.toString()));

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).supersedeUnfinished(snippetId, OutboxType.LINT);
        verify(repository).save(saved.capture());
        assertEquals(eventId, saved.getValue().getId());
        assertEquals(OutboxStatus.PENDING, saved.getValue().getStatus());
        assertEquals("{\"eventId\":\"" + eventId + "\"}", saved.getValue().getPayload());
        verify(publisher, never()).publish(any(), any());
    }

    @Test
    void enqueueMarksTheSnippetPendingForThatJob() {
        Snippet snippet = new Snippet(snippetId, "s", "", "printscript", "1.0");
        snippet.setLintStatus(SnippetStatus.FAILED);
        snippet.setLintViolations(List.of("old"));
        snippet.setFormatStatus(SnippetStatus.PASSED);
        when(snippetRepository.findById(snippetId)).thenReturn(Optional.of(snippet));

        service.enqueue(OutboxType.LINT, snippetId, "user-1", id -> Map.of());
        assertEquals(SnippetStatus.PENDING, snippet.getLintStatus());
        assertEquals(List.of(), snippet.getLintViolations());
        assertEquals(SnippetStatus.PASSED, snippet.getFormatStatus());

        service.enqueue(OutboxType.FORMAT, snippetId, "user-1", id -> Map.of());
        assertEquals(SnippetStatus.PENDING, snippet.getFormatStatus());
        verify(snippetRepository, times(2)).save(snippet);
    }

    @Test
    void relayPublishesPendingRequestsAndMarksThemSent() {
        OutboxEvent event = pending();
        pendingRows(event);

        service.relay();

        verify(publisher).publish(OutboxType.LINT, "{}");
        assertEquals(OutboxStatus.SENT, event.getStatus());
        assertEquals(1, event.getAttempts());
        assertEquals(NOW, event.getLastAttemptAt());
    }

    @Test
    void aRequestThatCouldNotBePublishedStaysPendingAndTheRestOfTheBatchContinues() {
        OutboxEvent broken = pending();
        OutboxEvent healthy =
                new OutboxEvent(
                        UUID.randomUUID(),
                        OutboxType.FORMAT,
                        UUID.randomUUID(),
                        "user-1",
                        "{\"ok\":true}",
                        NOW);
        pendingRows(broken, healthy);
        doThrow(new IllegalStateException("redis down"))
                .when(publisher)
                .publish(OutboxType.LINT, "{}");

        service.relay();

        assertEquals(OutboxStatus.PENDING, broken.getStatus());
        assertEquals(1, broken.getAttempts());
        assertEquals("redis down", broken.getLastError());
        assertEquals(OutboxStatus.SENT, healthy.getStatus());
    }

    @Test
    void aRequestWithoutResultIsSentAgain() {
        OutboxEvent event = pending();
        event.markSent(NOW.minus(RETRY_AFTER).minusSeconds(1));
        unansweredRows(event);

        service.relay();

        verify(publisher, times(1)).publish(OutboxType.LINT, "{}");
        assertEquals(2, event.getAttempts());
        assertEquals(NOW, event.getLastAttemptAt());
    }

    @Test
    void afterTheMaximumAttemptsTheSnippetIsMarkedFailedAndSkipped() {
        OutboxEvent event = pending();
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            event.markSent(NOW.minus(RETRY_AFTER).minusSeconds(1));
        }
        unansweredRows(event);
        Snippet snippet = new Snippet();
        when(snippetRepository.findById(snippetId)).thenReturn(Optional.of(snippet));

        service.relay();

        verify(publisher, never()).publish(any(), any());
        assertEquals(OutboxStatus.FAILED, event.getStatus());
        assertEquals(SnippetStatus.FAILED, snippet.getLintStatus());
        assertEquals(
                List.of(String.format(OutboxService.GAVE_UP, MAX_ATTEMPTS)),
                snippet.getLintViolations());
        verify(snippetRepository).save(snippet);
    }

    @Test
    void theFirstResultCompletesTheRequestAndADuplicateIsIgnored() {
        OutboxEvent event = pending();
        event.markSent(NOW);
        when(repository.findById(event.getId())).thenReturn(Optional.of(event));

        assertTrue(service.complete(event.getId()));
        assertEquals(OutboxStatus.DONE, event.getStatus());
        assertFalse(service.complete(event.getId()));
    }

    @Test
    void resultsWithoutEventIdOrFromUnknownRequestsAreApplied() {
        UUID unknown = UUID.randomUUID();
        when(repository.findById(unknown)).thenReturn(Optional.empty());

        assertTrue(service.complete(null));
        assertTrue(service.complete(unknown));
        assertNotNull(unknown);
    }
}
