package com.suraj.groundly.documentprocessing.service.live;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties.Transport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;

class DocumentStatusRelayTest {

    private static final String POSTGRES = "jdbc:postgresql://db:5432/documents";

    private final DocumentEventHub hub = mock(DocumentEventHub.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final LiveEventsProperties properties = new LiveEventsProperties();
    private final DocumentStatusChange change =
            DocumentEventHubTest.change(UUID.randomUUID(), "asha", DocumentProcessingStatus.READY);

    @Test
    void withPostgresAChangeIsSentAsANotificationForEveryInstance() {
        relay(POSTGRES).onChange(change);

        verify(jdbc)
                .queryForList(
                        eq(DocumentStatusRelay.NOTIFY_SQL),
                        eq("document_status"),
                        contains("\"ownerId\":\"asha\""));
        verifyNoInteractions(hub);
    }

    @Test
    void whenTheNotificationFailsThisInstancesStreamsStillHearIt() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenThrow(new QueryTimeoutException("slow"));

        relay(POSTGRES).onChange(change);

        verify(hub).publish(change);
    }

    @Test
    void withAnotherDatabaseOrLocalTransportTheChangeStaysOnThisInstance() {
        relay("jdbc:h2:mem:test").onChange(change);
        properties.setTransport(Transport.LOCAL);
        relay(POSTGRES).onChange(change);

        verify(hub, org.mockito.Mockito.times(2)).publish(change);
        verifyNoInteractions(jdbc);
    }

    @Test
    void nothingIsSentWhenLiveProgressIsOff() {
        properties.setEnabled(false);

        relay(POSTGRES).onChange(change);

        verifyNoInteractions(jdbc);
        verify(hub, never()).publish(any());
    }

    @Test
    void thePostgresTransportCanBeForcedOrChosenFromTheDatabaseAddress() {
        properties.setTransport(Transport.POSTGRES);
        org.assertj.core.api.Assertions.assertThat(LiveTransport.usesPostgres(properties, null))
                .isTrue();
        properties.setTransport(Transport.AUTO);
        org.assertj.core.api.Assertions.assertThat(LiveTransport.usesPostgres(properties, null))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(LiveTransport.usesPostgres(properties, POSTGRES))
                .isTrue();
    }

    private DocumentStatusRelay relay(String url) {
        return new DocumentStatusRelay(hub, jdbc, mapper, properties, url);
    }
}
