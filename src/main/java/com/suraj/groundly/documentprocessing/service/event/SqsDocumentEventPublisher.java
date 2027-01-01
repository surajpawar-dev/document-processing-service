package com.suraj.groundly.documentprocessing.service.event;

import com.suraj.groundly.documentprocessing.config.ResilienceNames;
import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.exception.EventPublishException;
import com.suraj.groundly.documentprocessing.platform.outbox.MessageSender;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Sends the event straight to SQS. Used only when the outbox is turned off. */
@Component
@ConditionalOnExpression("'${app.events.publisher:sqs}' == 'sqs' and !${outbox.enabled:false}")
public class SqsDocumentEventPublisher implements DocumentEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SqsDocumentEventPublisher.class);

    private final MessageSender sender;
    private final DocumentEventSerializer serializer;

    public SqsDocumentEventPublisher(MessageSender sender, DocumentEventSerializer serializer) {
        this.sender = sender;
        this.serializer = serializer;
    }

    @Override
    @Retry(name = ResilienceNames.SQS)
    public void publishDocumentReady(DocumentReadyEvent event) {
        String queueUrl = serializer.documentReadyQueueUrl();
        try {
            sender.send(
                    queueUrl,
                    serializer.toJson(event),
                    serializer.messageGroup(event),
                    serializer.deduplicationId(event));
        } catch (RuntimeException ex) {
            throw new EventPublishException("Unable to send document ready event", ex);
        }
        log.info(
                "Published document ready event documentId={} chunkCount={}",
                event.documentId(),
                event.chunkCount());
    }

    @Override
    @Retry(name = ResilienceNames.SQS)
    public void publishDocumentDeleted(DocumentDeletedEvent event) {
        try {
            sender.send(
                    serializer.documentDeletedQueueUrl(),
                    serializer.toJson(event),
                    serializer.messageGroup(event),
                    serializer.deduplicationId(event));
        } catch (RuntimeException ex) {
            throw new EventPublishException("Unable to send document deleted event", ex);
        }
        log.info("Published document deleted event documentId={}", event.documentId());
    }
}
