package com.suraj.groundly.documentprocessing.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * Long-polls one SQS queue and hands each message to {@link #handle}.
 *
 * <p>A message is deleted when it was handled, or when it can never succeed (bad JSON or a
 * validation error). Any other failure leaves it on the queue, so SQS delivers it again and moves
 * it to the dead-letter queue after the redrive policy's maximum receive count.
 */
abstract class AbstractSqsPoller<T> {

    /** Name of the timer and span recorded for each message. */
    static final String OBSERVATION_NAME = "groundly.sqs.message";

    static final String QUEUE_TAG = "queue";

    private static final char PATH_SEPARATOR = '/';

    private final Logger log = LoggerFactory.getLogger(getClass());

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final AwsProperties awsProperties;
    private final Class<T> messageType;
    private final ObservationRegistry observationRegistry;

    AbstractSqsPoller(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            AwsProperties awsProperties,
            Class<T> messageType,
            ObservationRegistry observationRegistry) {
        this.observationRegistry = observationRegistry;
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.awsProperties = awsProperties;
        this.messageType = messageType;
    }

    protected abstract String queueUrl(AwsProperties.Sqs sqs);

    protected abstract void handle(T message);

    protected void pollOnce() {
        var sqs = awsProperties.getSqs();
        var queueUrl = queueUrl(sqs);
        if (StringUtils.isBlank(queueUrl)) {
            log.warn("SQS listener is enabled but its queue URL is not configured");
            return;
        }
        var request =
                ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(sqs.getMaxMessages())
                        .waitTimeSeconds(sqs.getWaitTimeSeconds())
                        .visibilityTimeout(sqs.getVisibilityTimeoutSeconds())
                        .build();
        try {
            for (Message message : sqsClient.receiveMessage(request).messages()) {
                process(queueUrl, message);
            }
        } catch (RuntimeException ex) {
            log.error("Unable to receive messages queueUrl={}", queueUrl, ex);
        }
    }

    private void process(String queueUrl, Message message) {
        // Each message gets its own span and timer, tagged with the queue it came from
        Observation.createNotStarted(OBSERVATION_NAME, observationRegistry)
                .lowCardinalityKeyValue(QUEUE_TAG, queueName(queueUrl))
                .observe(() -> handleAndAcknowledge(queueUrl, message));
    }

    static String queueName(String queueUrl) {
        return queueUrl.substring(queueUrl.lastIndexOf(PATH_SEPARATOR) + 1);
    }

    private void handleAndAcknowledge(String queueUrl, Message message) {
        try {
            handle(objectMapper.readValue(message.body(), messageType));
            delete(queueUrl, message);
        } catch (JsonProcessingException | ValidationException ex) {
            log.error(
                    "Discarding message that cannot be processed messageId={} reason={}",
                    message.messageId(),
                    ex.getMessage());
            delete(queueUrl, message);
        } catch (RuntimeException ex) {
            log.error(
                    "Message handling failed, it will be retried messageId={}",
                    message.messageId(),
                    ex);
        }
    }

    private void delete(String queueUrl, Message message) {
        sqsClient.deleteMessage(
                DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build());
    }
}
