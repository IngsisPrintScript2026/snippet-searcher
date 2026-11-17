package com.ingsis.snippetManager.outbox;

/**
 * PENDING: stored, not published yet. SENT: published, waiting for the result. DONE: the result
 * arrived. FAILED: gave up after the maximum attempts (the snippet is skipped). SUPERSEDED: a newer
 * request for the same snippet replaced it.
 */
public enum OutboxStatus {
    PENDING,
    SENT,
    DONE,
    FAILED,
    SUPERSEDED
}
