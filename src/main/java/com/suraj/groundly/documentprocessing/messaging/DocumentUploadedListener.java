package com.suraj.groundly.documentprocessing.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.dto.DocumentUploadedEvent;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import com.suraj.groundly.documentprocessing.service.DocumentProcessingService;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/** Starts processing for each document-uploaded message from the upload service. */
@Component
@ConditionalOnProperty(prefix = "app.aws.sqs", name = "listener-enabled", havingValue = "true")
public class DocumentUploadedListener extends AbstractSqsPoller<DocumentUploadedEvent> {

    private final DocumentProcessingService documentProcessingService;

    public DocumentUploadedListener(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            AwsProperties awsProperties,
            ObservationRegistry observationRegistry,
            DocumentProcessingService documentProcessingService) {
        super(
                sqsClient,
                objectMapper,
                awsProperties,
                DocumentUploadedEvent.class,
                observationRegistry);
        this.documentProcessingService = documentProcessingService;
    }

    @Scheduled(fixedDelayString = "${app.aws.sqs.poll-delay-ms:500}")
    public void poll() {
        pollOnce();
    }

    @Override
    protected String queueUrl(AwsProperties.Sqs sqs) {
        return sqs.getDocumentUploadedQueueUrl();
    }

    @Override
    protected void handle(DocumentUploadedEvent event) {
        documentProcessingService.process(event.toProcessRequest());
    }
}
