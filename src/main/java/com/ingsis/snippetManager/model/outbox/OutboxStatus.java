package com.ingsis.snippetManager.model.outbox;

public enum OutboxStatus {
    PENDING,
    SENT,
    DONE,
    FAILED,
    SUPERSEDED
}
