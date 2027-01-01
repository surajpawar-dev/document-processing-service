package com.suraj.groundly.documentprocessing.service.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import com.suraj.groundly.documentprocessing.controller.DocumentEventsController;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.ErrorCode;
import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DocumentEventHubTest {

    private final LiveEventsProperties properties = new LiveEventsProperties();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final DocumentEventHub hub = new DocumentEventHub(properties, meters);
    private final Caller caller = mock(Caller.class);
    private final MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new DocumentEventsController(hub, caller)).build();

    @AfterEach
    void close() {
        hub.destroy();
    }

    @Test
    void eachPersonHearsOnlyAboutTheirOwnDocumentsAndAServiceHearsAboutAll() throws Exception {
        MockHttpServletResponse asha = open(Optional.of("asha"));
        MockHttpServletResponse ravi = open(Optional.of("ravi"));
        MockHttpServletResponse everyone = open(Optional.empty());
        UUID ashas = UUID.randomUUID();

        hub.publish(change(ashas, "asha", DocumentProcessingStatus.CHUNKING));
        hub.publish(change(UUID.randomUUID(), "ravi", DocumentProcessingStatus.INDEXED));

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(body(everyone)).contains("INDEXED", "CHUNKING"));
        assertThat(body(asha))
                .contains("event:ready")
                .contains("event:status")
                .contains("id:" + ashas + ":CHUNKING")
                .contains("\"progress\":50")
                .contains("lease.pdf")
                .doesNotContain("INDEXED")
                .doesNotContain("ownerId");
        assertThat(body(ravi)).contains("INDEXED").doesNotContain("CHUNKING");
        assertThat(hub.openStreams()).isEqualTo(3);
        assertThat(meters.get(DocumentEventHub.STREAMS_METRIC).gauge().value()).isEqualTo(3);
    }

    @Test
    void theStreamAsksProxiesNotToBufferIt() throws Exception {
        when(caller.ownerScope()).thenReturn(Optional.of("asha"));

        mvc.perform(get("/documents/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void idleStreamsGetAKeepAliveLine() throws Exception {
        MockHttpServletResponse asha = open(Optional.of("asha"));

        hub.keepAlive();

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(body(asha)).contains(":keep-alive"));
    }

    @Test
    void aPersonMayOpenOnlyAFewStreamsAndTheServerOnlySoMany() {
        properties.setMaxStreamsPerPerson(2);
        properties.setMaxStreams(3);
        Optional<String> asha = Optional.of("asha");
        Optional<String> ravi = Optional.of("ravi");
        Optional<String> admin = Optional.of("admin");
        Optional<String> all = Optional.empty();
        hub.subscribe(asha, asha);
        hub.subscribe(asha, asha);

        assertThatThrownBy(() -> hub.subscribe(asha, asha))
                .isInstanceOf(ApplicationException.class)
                .extracting(ex -> ((ApplicationException) ex).errorCode())
                .isEqualTo(ErrorCode.TOO_MANY_LIVE_STREAMS);
        hub.subscribe(admin, all);
        assertThatThrownBy(() -> hub.subscribe(ravi, ravi))
                .isInstanceOf(ApplicationException.class)
                .hasMessageContaining("too many");
    }

    @Test
    void streamsAreRefusedWhenLiveProgressIsOff() {
        properties.setEnabled(false);
        Optional<String> asha = Optional.of("asha");

        assertThatThrownBy(() -> hub.subscribe(asha, asha))
                .isInstanceOf(ApplicationException.class)
                .extracting(ex -> ((ApplicationException) ex).errorCode())
                .isEqualTo(ErrorCode.LIVE_EVENTS_OFF);
    }

    @Test
    void aClosedStreamIsDroppedAndNothingIsSentOnceTheHubStops() {
        var emitter = hub.subscribe(Optional.of("asha"), Optional.of("asha"));
        emitter.complete();
        hub.publish(change(UUID.randomUUID(), "asha", DocumentProcessingStatus.READING));

        await().atMost(Duration.ofSeconds(5)).until(() -> hub.openStreams() == 0);

        hub.destroy();
        hub.publish(change(UUID.randomUUID(), "asha", DocumentProcessingStatus.READING));
        hub.keepAlive();
        assertThat(hub.openStreams()).isZero();
    }

    @Test
    void progressRunsFromReceivedToIndexedAndAFailureIsFinished() {
        assertThat(DocumentProcessingStatus.RECEIVED.progressPercent()).isEqualTo(13);
        assertThat(DocumentProcessingStatus.READY.progressPercent()).isEqualTo(88);
        assertThat(DocumentProcessingStatus.INDEXED.progressPercent()).isEqualTo(100);
        assertThat(DocumentProcessingStatus.FAILED.progressPercent()).isEqualTo(100);
        assertThat(
                        new DocumentStatusChange(
                                        UUID.randomUUID(),
                                        "asha",
                                        "a.pdf",
                                        null,
                                        null,
                                        null,
                                        Instant.now())
                                .toProgress()
                                .progress())
                .isZero();
    }

    private MockHttpServletResponse open(Optional<String> scope) throws Exception {
        when(caller.id()).thenReturn(scope.isPresent() ? scope : Optional.of("service"));
        when(caller.ownerScope()).thenReturn(scope);
        int before = hub.openStreams();
        MockHttpServletResponse response =
                mvc.perform(get("/documents/events").accept(MediaType.TEXT_EVENT_STREAM))
                        .andExpect(request().asyncStarted())
                        .andReturn()
                        .getResponse();
        await().atMost(Duration.ofSeconds(5)).until(() -> hub.openStreams() == before + 1);
        await().atMost(Duration.ofSeconds(5)).until(() -> body(response).contains("event:ready"));
        return response;
    }

    private static String body(MockHttpServletResponse response) throws Exception {
        return response.getContentAsString();
    }

    static DocumentStatusChange change(UUID id, String owner, DocumentProcessingStatus status) {
        return new DocumentStatusChange(
                id, owner, "lease.pdf", status, 4, null, Instant.parse("2026-12-31T10:00:00Z"));
    }
}
