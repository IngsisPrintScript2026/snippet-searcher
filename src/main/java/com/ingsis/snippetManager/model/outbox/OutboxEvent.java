package com.ingsis.snippetManager.model.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_event", indexes = @Index(name = "idx_outbox_status", columnList = "status"))
public class OutboxEvent {

    @Id private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxType type;

    @Column(nullable = false)
    private UUID snippetId;

    @Column(nullable = false)
    private String ownerId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant lastAttemptAt;

    @Column(columnDefinition = "TEXT")
    private String lastError;

    public OutboxEvent() {}

    public OutboxEvent(
            UUID id,
            OutboxType type,
            UUID snippetId,
            String ownerId,
            String payload,
            Instant createdAt) {
        this.id = id;
        this.type = type;
        this.snippetId = snippetId;
        this.ownerId = ownerId;
        this.payload = payload;
        this.status = OutboxStatus.PENDING;
        this.attempts = 0;
        this.createdAt = createdAt;
    }

    public void markSent(Instant when) {
        this.status = OutboxStatus.SENT;
        this.attempts++;
        this.lastAttemptAt = when;
        this.lastError = null;
    }

    public void markPublishFailed(Instant when, String error) {
        this.attempts++;
        this.lastAttemptAt = when;
        this.lastError = error;
    }

    public void markFailed(String error) {
        this.status = OutboxStatus.FAILED;
        this.lastError = error;
    }

    public void markDone() {
        this.status = OutboxStatus.DONE;
    }

    public UUID getId() {
        return id;
    }

    public OutboxType getType() {
        return type;
    }

    public UUID getSnippetId() {
        return snippetId;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }
}
