package com.suraj.groundly.documentprocessing.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.dto.EmbeddingCreatedEvent;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import com.suraj.groundly.documentprocessing.service.DocumentProcessingService;
import io.micrometer.observation.ObservationRegistry;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Applies the embedding service's result to the document: INDEXED when its vectors are stored,
 * FAILED when the embedding service gave up after its last retry.
 */
@Component
@ConditionalOnProperty(prefix = "app.aws.sqs", name = "listener-enabled", havingValue = "true")
public class EmbeddingCreatedListener extends AbstractSqsPoller<EmbeddingCreatedEvent> {

    private static final Set<String> SUCCESS_STATUSES = Set.of("READY", "COMPLETED");
    private static final String FAILED_STATUS = "FAILED";

    private final DocumentProcessingService documentProcessingService;

    public EmbeddingCreatedListener(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            AwsProperties awsProperties,
            ObservationRegistry observationRegistry,
            DocumentProcessingService documentProcessingService) {
        super(
                sqsClient,
                objectMapper,
                awsProperties,
                EmbeddingCreatedEvent.class,
                observationRegistry);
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
        if (event.documentId() == null || event.status() == null) {
            return;
        }
        var status = event.status().toUpperCase(Locale.ROOT);
        if (SUCCESS_STATUSES.contains(status)) {
            documentProcessingService.markIndexed(event.documentId());
        } else if (FAILED_STATUS.equals(status)) {
            documentProcessingService.markEmbeddingFailed(event.documentId(), event.errorMessage());
        }
    }
}
