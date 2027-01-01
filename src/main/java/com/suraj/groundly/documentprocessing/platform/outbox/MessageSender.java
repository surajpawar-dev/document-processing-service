package com.suraj.groundly.documentprocessing.platform.outbox;

/** Delivers one outbox message to its destination, for example an SQS queue. */
public interface MessageSender {

    void send(String destination, String body, String messageGroup, String deduplicationId);
}
