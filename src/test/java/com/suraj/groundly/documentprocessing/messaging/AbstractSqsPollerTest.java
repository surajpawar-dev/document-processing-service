package com.suraj.groundly.documentprocessing.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.properties.AwsProperties;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

class AbstractSqsPollerTest {

    private static final String QUEUE_URL = "http://localhost:4566/000000000000/document-ready";

    private final SqsClient sqsClient = mock(SqsClient.class);
    private final List<Observation.Context> observed = new ArrayList<>();
    private final List<String> handled = new ArrayList<>();
    private TextPoller poller;

    @BeforeEach
    void setUp() {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new Recorder(observed));
        poller = new TextPoller(sqsClient, registry, handled);
    }

    @Test
    void eachMessageIsObservedWithItsQueueAndThenDeleted() {
        receive("\"hello\"");

        poller.pollOnce();

        assertThat(handled).containsExactly("hello");
        assertThat(observed).hasSize(1);
        Observation.Context context = observed.get(0);
        assertThat(context.getName()).isEqualTo(AbstractSqsPoller.OBSERVATION_NAME);
        assertThat(context.getLowCardinalityKeyValue(AbstractSqsPoller.QUEUE_TAG).getValue())
                .isEqualTo("document-ready");
        verify(sqsClient).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void aMessageThatIsNotJsonIsDiscarded() {
        receive("not json");

        poller.pollOnce();

        assertThat(handled).isEmpty();
        verify(sqsClient).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void aFailedMessageStaysOnTheQueue() {
        receive("\"fail\"");

        poller.pollOnce();

        assertThat(observed).singleElement().satisfies(c -> assertThat(c.getError()).isNull());
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void theQueueNameIsTheLastPartOfTheUrl() {
        assertThat(AbstractSqsPoller.queueName(QUEUE_URL)).isEqualTo("document-ready");
        assertThat(AbstractSqsPoller.queueName("plain")).isEqualTo("plain");
    }

    private void receive(String body) {
        when(sqsClient.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(
                        ReceiveMessageResponse.builder()
                                .messages(
                                        Message.builder()
                                                .messageId("m-1")
                                                .receiptHandle("r-1")
                                                .body(body)
                                                .build())
                                .build());
    }

    private static final class TextPoller extends AbstractSqsPoller<String> {

        private final List<String> handled;

        TextPoller(SqsClient sqsClient, ObservationRegistry registry, List<String> handled) {
            super(sqsClient, new ObjectMapper(), new AwsProperties(), String.class, registry);
            this.handled = handled;
        }

        @Override
        protected String queueUrl(AwsProperties.Sqs sqs) {
            return QUEUE_URL;
        }

        @Override
        protected void handle(String message) {
            if ("fail".equals(message)) {
                throw new IllegalStateException("handler failed");
            }
            handled.add(message);
        }
    }

    private record Recorder(List<Observation.Context> observed)
            implements ObservationHandler<Observation.Context> {

        @Override
        public void onStop(Observation.Context context) {
            observed.add(context);
        }

        @Override
        public boolean supportsContext(Observation.Context context) {
            return true;
        }
    }
}
