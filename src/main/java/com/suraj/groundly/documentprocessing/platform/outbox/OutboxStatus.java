package com.suraj.groundly.documentprocessing.platform.outbox;

/** Where an outbox event stands. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
