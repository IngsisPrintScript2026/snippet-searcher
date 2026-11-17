package com.ingsis.snippetManager.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    List<OutboxEvent> findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus status);

    List<OutboxEvent> findTop50ByStatusAndLastAttemptAtBeforeOrderByLastAttemptAtAsc(
            OutboxStatus status, Instant before);

    /** Last request made for a snippet: tells who its owner is. */
    Optional<OutboxEvent> findFirstBySnippetIdOrderByCreatedAtDesc(UUID snippetId);

    /** A newer request for the same snippet makes the unfinished ones obsolete. */
    @Modifying
    @Query(
            "update OutboxEvent e set e.status ="
                + " com.ingsis.snippetManager.outbox.OutboxStatus.SUPERSEDED where e.snippetId ="
                + " :snippetId and e.type = :type and e.status in"
                + " (com.ingsis.snippetManager.outbox.OutboxStatus.PENDING,"
                + " com.ingsis.snippetManager.outbox.OutboxStatus.SENT)")
    int supersedeUnfinished(@Param("snippetId") UUID snippetId, @Param("type") OutboxType type);
}
