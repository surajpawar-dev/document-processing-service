package com.suraj.rag.documentprocessing.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.rag.documentprocessing.dto.EmbeddingCreatedEvent;
import com.suraj.rag.documentprocessing.properties.AwsProperties;
import com.suraj.rag.documentprocessing.service.DocumentProcessingService;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/** Marks documents INDEXED when the embedding service reports their vectors are stored. */
@Component
@ConditionalOnProperty(prefix = "app.aws.sqs", name = "listener-enabled", havingValue = "true")
public class EmbeddingCreatedListener extends AbstractSqsPoller<EmbeddingCreatedEvent> {

    private static final Set<String> SUCCESS_STATUSES = Set.of("READY", "COMPLETED");

    private final DocumentProcessingService documentProcessingService;

    public EmbeddingCreatedListener(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            AwsProperties awsProperties,
            DocumentProcessingService documentProcessingService) {
        super(sqsClient, objectMapper, awsProperties, EmbeddingCreatedEvent.class);
        this.documentProcessingService = documentProcessingService;
    }

    @Scheduled(fixedDelayString = "${app.aws.sqs.poll-delay-ms:500}")
    public void poll() {
        pollOnce();
    }

    @Override
    protected String queueUrl(AwsProperties.Sqs sqs) {
        return sqs.getEmbeddingCreatedQueueUrl();
    }

    @Override
    protected void handle(EmbeddingCreatedEvent event) {
        if (event.documentId() != null
                && event.status() != null
                && SUCCESS_STATUSES.contains(event.status().toUpperCase(Locale.ROOT))) {
            documentProcessingService.markIndexed(event.documentId());
        }
    }
}
