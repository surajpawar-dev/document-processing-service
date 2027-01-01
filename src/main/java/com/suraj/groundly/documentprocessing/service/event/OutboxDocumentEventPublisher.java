package com.suraj.groundly.documentprocessing.service.event;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.platform.outbox.OutboxMessage;
import com.suraj.groundly.documentprocessing.platform.outbox.OutboxWriter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Saves the event in the outbox table, inside the transaction that marks the document READY. The
 * outbox relay sends it afterwards, so a saved READY status always leads to a sent event.
 */
@Component
@ConditionalOnExpression("'${app.events.publisher:sqs}' == 'sqs' and ${outbox.enabled:false}")
public class OutboxDocumentEventPublisher implements DocumentEventPublisher {

    static final String DOCUMENT_READY = "DocumentReady";
    static final String DOCUMENT_DELETED = "DocumentDeleted";

    private final OutboxWriter writer;
    private final DocumentEventSerializer serializer;

    public OutboxDocumentEventPublisher(OutboxWriter writer, DocumentEventSerializer serializer) {
        this.writer = writer;
        this.serializer = serializer;
    }

    @Override
    public void publishDocumentReady(DocumentReadyEvent event) {
        writer.enqueue(
                new OutboxMessage(
                        event.documentId(),
                        DOCUMENT_READY,
                        serializer.documentReadyQueueUrl(),
                        serializer.messageGroup(event),
                        serializer.deduplicationId(event),
                        serializer.toJson(event)));
    }

    @Override
    public void publishDocumentDeleted(DocumentDeletedEvent event) {
        writer.enqueue(
                new OutboxMessage(
                        event.documentId(),
                        DOCUMENT_DELETED,
                        serializer.documentDeletedQueueUrl(),
                        serializer.messageGroup(event),
                        serializer.deduplicationId(event),
                        serializer.toJson(event)));
    }
}
