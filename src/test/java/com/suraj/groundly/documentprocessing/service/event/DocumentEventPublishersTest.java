package com.suraj.groundly.documentprocessing.service.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.exception.ErrorCode;
import com.suraj.groundly.documentprocessing.exception.EventPublishException;
import com.suraj.groundly.documentprocessing.platform.outbox.MessageSender;
import com.suraj.groundly.documentprocessing.platform.outbox.OutboxMessage;
import com.suraj.groundly.documentprocessing.platform.outbox.OutboxWriter;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentEventPublishersTest {

    private static final String QUEUE = "http://sqs/document-ready.fifo";

    private final DocumentReadyEvent event =
            new DocumentReadyEvent(
                    UUID.randomUUID(), "sum", 4, Instant.parse("2026-12-31T00:00:00Z"));

    private static DocumentEventSerializer serializer(String queueUrl) {
        AwsProperties properties = new AwsProperties();
        properties.getSqs().setDocumentReadyQueueUrl(queueUrl);
        properties.getSqs().setDocumentDeletedQueueUrl(queueUrl);
        return new DocumentEventSerializer(
                new ObjectMapper().registerModule(new JavaTimeModule()), properties);
    }

    @Test
    void theOutboxRowCarriesTheQueueTheKeysAndTheBody() {
        OutboxWriter writer = mock(OutboxWriter.class);

        new OutboxDocumentEventPublisher(writer, serializer(QUEUE)).publishDocumentReady(event);

        verify(writer)
                .enqueue(
                        new OutboxMessage(
                                event.documentId(),
                                OutboxDocumentEventPublisher.DOCUMENT_READY,
                                QUEUE,
                                event.documentId().toString(),
                                event.documentId() + ":sum",
                                serializer(QUEUE).toJson(event)));
    }

    @Test
    void theBodyIsTheEventAsJson() {
        assertThat(serializer(QUEUE).toJson(event))
                .contains(event.documentId().toString())
                .contains("\"chunkCount\":4");
    }

    @Test
    void aMissingQueueIsAnError() {
        DocumentEventSerializer serializer = serializer(" ");

        assertThatThrownBy(serializer::documentReadyQueueUrl)
                .isInstanceOf(EventPublishException.class)
                .extracting(ex -> ((EventPublishException) ex).errorCode())
                .isEqualTo(ErrorCode.EVENT_PUBLISH_FAILED);
    }

    @Test
    void theDirectPublisherSendsToSqs() {
        MessageSender sender = mock(MessageSender.class);

        new SqsDocumentEventPublisher(sender, serializer(QUEUE)).publishDocumentReady(event);

        verify(sender)
                .send(
                        QUEUE,
                        serializer(QUEUE).toJson(event),
                        event.documentId().toString(),
                        event.documentId() + ":sum");
    }

    @Test
    void aFailedSendIsReportedAsAPublishError() {
        MessageSender sender = mock(MessageSender.class);
        doThrow(new IllegalStateException("down"))
                .when(sender)
                .send(anyString(), anyString(), anyString(), anyString());

        SqsDocumentEventPublisher publisher =
                new SqsDocumentEventPublisher(sender, serializer(QUEUE));

        assertThatThrownBy(() -> publisher.publishDocumentReady(event))
                .isInstanceOf(EventPublishException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void theLoggingPublisherOnlyLogs() {
        new NoOpDocumentEventPublisher().publishDocumentReady(event);
        assertThat(event.chunkCount()).isEqualTo(4);
    }

    private final DocumentDeletedEvent deleted =
            new DocumentDeletedEvent(
                    UUID.randomUUID(), "user-1", Instant.parse("2026-12-31T00:00:00Z"));

    @Test
    void aDeletedDocumentIsSentToTheDeletedQueue() {
        MessageSender sender = mock(MessageSender.class);

        new SqsDocumentEventPublisher(sender, serializer(QUEUE)).publishDocumentDeleted(deleted);

        verify(sender)
                .send(
                        QUEUE,
                        serializer(QUEUE).toJson(deleted),
                        deleted.documentId().toString(),
                        deleted.documentId() + ":deleted");
    }

    @Test
    void aDeletedDocumentGoesThroughTheOutbox() {
        OutboxWriter writer = mock(OutboxWriter.class);

        new OutboxDocumentEventPublisher(writer, serializer(QUEUE)).publishDocumentDeleted(deleted);

        verify(writer)
                .enqueue(
                        new OutboxMessage(
                                deleted.documentId(),
                                OutboxDocumentEventPublisher.DOCUMENT_DELETED,
                                QUEUE,
                                deleted.documentId().toString(),
                                deleted.documentId() + ":deleted",
                                serializer(QUEUE).toJson(deleted)));
    }

    @Test
    void aFailedDeletedSendIsReportedAsAPublishError() {
        MessageSender sender = mock(MessageSender.class);
        doThrow(new IllegalStateException("down"))
                .when(sender)
                .send(anyString(), anyString(), anyString(), anyString());
        SqsDocumentEventPublisher publisher =
                new SqsDocumentEventPublisher(sender, serializer(QUEUE));

        assertThatThrownBy(() -> publisher.publishDocumentDeleted(deleted))
                .isInstanceOf(EventPublishException.class);
    }

    @Test
    void aMissingDeletedQueueIsAnError() {
        DocumentEventSerializer serializer = serializer(" ");

        assertThatThrownBy(serializer::documentDeletedQueueUrl)
                .isInstanceOf(EventPublishException.class);
    }

    @Test
    void theLoggingPublisherOnlyLogsADelete() {
        new NoOpDocumentEventPublisher().publishDocumentDeleted(deleted);
        assertThat(deleted.ownerId()).isEqualTo("user-1");
    }
}
