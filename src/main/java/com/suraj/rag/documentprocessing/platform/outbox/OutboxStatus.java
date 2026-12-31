package com.suraj.rag.documentprocessing.platform.outbox;

/** Where an outbox event stands. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
