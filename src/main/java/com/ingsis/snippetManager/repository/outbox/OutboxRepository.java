package com.ingsis.snippetManager.repository.outbox;

import com.ingsis.snippetManager.model.outbox.OutboxEvent;
import com.ingsis.snippetManager.model.outbox.OutboxStatus;
import com.ingsis.snippetManager.model.outbox.OutboxType;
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

    Optional<OutboxEvent> findFirstBySnippetIdOrderByCreatedAtDesc(UUID snippetId);

    @Modifying
    @Query(
            "update OutboxEvent e set e.status ="
                    + " com.ingsis.snippetManager.model.outbox.OutboxStatus.SUPERSEDED where"
                    + " e.snippetId = :snippetId and e.type = :type and e.status in"
                    + " (com.ingsis.snippetManager.model.outbox.OutboxStatus.PENDING,"
                    + " com.ingsis.snippetManager.model.outbox.OutboxStatus.SENT)")
    int supersedeUnfinished(@Param("snippetId") UUID snippetId, @Param("type") OutboxType type);
}
