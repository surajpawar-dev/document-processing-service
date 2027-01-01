package com.suraj.groundly.documentprocessing.service.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.exception.EventPublishException;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/** Turns events into queue messages: the body, the queue and the FIFO keys. */
@Component
public class DocumentEventSerializer {

    private static final String KEY_SEPARATOR = ":";
    private static final String DELETED_SUFFIX = "deleted";

    private final ObjectMapper objectMapper;
    private final AwsProperties awsProperties;

    public DocumentEventSerializer(ObjectMapper objectMapper, AwsProperties awsProperties) {
        this.objectMapper = objectMapper;
        this.awsProperties = awsProperties;
    }

    public String toJson(DocumentReadyEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new EventPublishException("Unable to serialize document ready event", ex);
        }
    }

    public String toJson(DocumentDeletedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new EventPublishException("Unable to serialize document deleted event", ex);
        }
    }

    public String documentDeletedQueueUrl() {
        String queueUrl = awsProperties.getSqs().getDocumentDeletedQueueUrl();
        if (StringUtils.isBlank(queueUrl)) {
            throw new EventPublishException("Document deleted SQS queue URL is not configured");
        }
        return queueUrl;
    }

    public String messageGroup(DocumentDeletedEvent event) {
        return event.documentId().toString();
    }

    /** A document is deleted once, so its id alone is enough. */
    public String deduplicationId(DocumentDeletedEvent event) {
        return event.documentId() + KEY_SEPARATOR + DELETED_SUFFIX;
    }

    public String documentReadyQueueUrl() {
        String queueUrl = awsProperties.getSqs().getDocumentReadyQueueUrl();
        if (StringUtils.isBlank(queueUrl)) {
            throw new EventPublishException("Document ready SQS queue URL is not configured");
        }
        return queueUrl;
    }

    /** One FIFO group per document keeps its events in order. */
    public String messageGroup(DocumentReadyEvent event) {
        return event.documentId().toString();
    }

    /** The same document content is announced once, even if processing runs twice. */
    public String deduplicationId(DocumentReadyEvent event) {
        return event.documentId() + KEY_SEPARATOR + event.checksum();
    }
}
