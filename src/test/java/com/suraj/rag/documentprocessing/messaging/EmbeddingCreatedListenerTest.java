package com.suraj.rag.documentprocessing.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.rag.documentprocessing.dto.EmbeddingCreatedEvent;
import com.suraj.rag.documentprocessing.properties.AwsProperties;
import com.suraj.rag.documentprocessing.service.DocumentProcessingService;
import io.micrometer.observation.ObservationRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.SqsClient;

class EmbeddingCreatedListenerTest {

    private final DocumentProcessingService service = mock(DocumentProcessingService.class);
    private final EmbeddingCreatedListener listener =
            new EmbeddingCreatedListener(
                    mock(SqsClient.class),
                    new ObjectMapper(),
                    new AwsProperties(),
                    ObservationRegistry.NOOP,
                    service);

    @Test
    void marksTheDocumentIndexedOnSuccess() {
        var documentId = UUID.randomUUID();

        listener.handle(new EmbeddingCreatedEvent(documentId, "READY", null));

        verify(service).markIndexed(documentId);
    }

    @Test
    void marksTheDocumentFailedWhenEmbeddingGaveUp() {
        var documentId = UUID.randomUUID();

        listener.handle(new EmbeddingCreatedEvent(documentId, "FAILED", "Ollama unreachable"));

        verify(service).markEmbeddingFailed(documentId, "Ollama unreachable");
    }

    @Test
    void ignoresOtherStatuses() {
        listener.handle(new EmbeddingCreatedEvent(UUID.randomUUID(), "PROCESSING", null));

        verifyNoInteractions(service);
    }
}
