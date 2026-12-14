package com.ingsis.snippetManager.repository.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ingsis.snippetManager.model.outbox.OutboxEvent;
import com.ingsis.snippetManager.model.outbox.OutboxStatus;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
class OutboxRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-11-10T12:00:00Z");

    @Autowired private OutboxRepository repository;

    @Autowired private EntityManager entityManager;

    private OutboxEvent save(OutboxType type, UUID snippetId, Instant createdAt) {
        return repository.save(
                new OutboxEvent(UUID.randomUUID(), type, snippetId, "user-1", "{}", createdAt));
    }

    @Test
    void pendingRequestsComeOutOldestFirst() {
        OutboxEvent newer = save(OutboxType.LINT, UUID.randomUUID(), NOW);
        OutboxEvent older = save(OutboxType.LINT, UUID.randomUUID(), NOW.minusSeconds(30));

        List<OutboxEvent> pending =
                repository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);

        assertEquals(
                List.of(older.getId(), newer.getId()),
                pending.stream().map(OutboxEvent::getId).toList());
    }

    @Test
    void onlySentRequestsOlderThanTheLimitAreUnanswered() {
        OutboxEvent old = save(OutboxType.LINT, UUID.randomUUID(), NOW);
        old.markSent(NOW.minusSeconds(120));
        OutboxEvent recent = save(OutboxType.LINT, UUID.randomUUID(), NOW);
        recent.markSent(NOW.minusSeconds(5));
        repository.saveAll(List.of(old, recent));

        List<OutboxEvent> unanswered =
                repository.findTop50ByStatusAndLastAttemptAtBeforeOrderByLastAttemptAtAsc(
                        OutboxStatus.SENT, NOW.minusSeconds(60));

        assertEquals(List.of(old.getId()), unanswered.stream().map(OutboxEvent::getId).toList());
    }

    @Test
    void aNewRequestSupersedesTheUnfinishedOnesOfTheSameSnippetAndType() {
        UUID snippetId = UUID.randomUUID();
        OutboxEvent pending = save(OutboxType.LINT, snippetId, NOW);
        OutboxEvent sent = save(OutboxType.LINT, snippetId, NOW);
        sent.markSent(NOW);
        OutboxEvent done = save(OutboxType.LINT, snippetId, NOW);
        done.markDone();
        repository.saveAll(List.of(sent, done));
        OutboxEvent otherType = save(OutboxType.FORMAT, snippetId, NOW);
        OutboxEvent otherSnippet = save(OutboxType.LINT, UUID.randomUUID(), NOW);
        repository.flush();

        int updated = repository.supersedeUnfinished(snippetId, OutboxType.LINT);
        entityManager.clear();

        assertEquals(2, updated);
        assertEquals(
                OutboxStatus.SUPERSEDED,
                repository.findById(pending.getId()).orElseThrow().getStatus());
        assertEquals(
                OutboxStatus.SUPERSEDED,
                repository.findById(sent.getId()).orElseThrow().getStatus());
        assertEquals(
                OutboxStatus.DONE, repository.findById(done.getId()).orElseThrow().getStatus());
        assertEquals(
                OutboxStatus.PENDING,
                repository.findById(otherType.getId()).orElseThrow().getStatus());
        assertEquals(
                OutboxStatus.PENDING,
                repository.findById(otherSnippet.getId()).orElseThrow().getStatus());
    }
}
