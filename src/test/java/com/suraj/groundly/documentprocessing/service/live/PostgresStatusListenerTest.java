package com.suraj.groundly.documentprocessing.service.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

class PostgresStatusListenerTest {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final LiveEventsProperties properties = new LiveEventsProperties();
    private final DocumentEventHub hub = mock(DocumentEventHub.class);
    private PostgresStatusListener listener;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @AfterEach
    void stopListener() {
        if (listener != null) {
            listener.stop();
        }
    }

    @Test
    void aChangeSentByAnyInstanceReachesThisInstancesStreams() {
        listener = start();
        var change =
                DocumentEventHubTest.change(
                        UUID.randomUUID(), "asha", DocumentProcessingStatus.INDEXED);

        new DocumentStatusRelay(hub, jdbc(), mapper, properties, POSTGRES.getJdbcUrl())
                .onChange(change);

        verify(hub, timeout(5000)).publish(change);
    }

    @Test
    void theListenerConnectsAgainAfterLosingItsConnection() {
        listener = start();
        jdbc().queryForList(
                        "select pg_terminate_backend(pid) from pg_stat_activity"
                                + " where query like 'LISTEN%' and pid <> pg_backend_pid()");
        await().atMost(Duration.ofSeconds(10)).until(() -> !listener.isListening());
        await().atMost(Duration.ofSeconds(10)).until(listener::isListening);

        jdbc().queryForList(
                        DocumentStatusRelay.NOTIFY_SQL,
                        properties.getChannel(),
                        "{\"documentId\":\"" + UUID.randomUUID() + "\",\"status\":\"READING\"}");

        verify(hub, timeout(5000))
                .publish(argThat(c -> c.status() == DocumentProcessingStatus.READING));
    }

    @Test
    void aMessageThatIsNotAStatusChangeIsIgnored() {
        listener = listener(properties);

        listener.dispatch("not json");

        verify(hub, never()).publish(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void itDoesNotStartWithoutPostgresOrWhenLiveProgressIsOff() {
        var props = new DataSourceProperties();
        props.setUrl("jdbc:h2:mem:test");
        listener = new PostgresStatusListener(properties, props, hub, mapper);
        listener.start();
        assertThat(listener.isRunning()).isFalse();

        properties.setEnabled(false);
        listener = listener(properties);
        listener.start();
        assertThat(listener.isRunning()).isFalse();
    }

    private PostgresStatusListener start() {
        properties.setReconnectDelay(Duration.ofMillis(200));
        properties.setListenTimeout(Duration.ofMillis(200));
        var started = listener(properties);
        started.start();
        started.start();
        assertThat(started.isRunning()).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(started::isListening);
        return started;
    }

    private PostgresStatusListener listener(LiveEventsProperties settings) {
        var props = new DataSourceProperties();
        props.setUrl(POSTGRES.getJdbcUrl());
        props.setUsername(POSTGRES.getUsername());
        props.setPassword(POSTGRES.getPassword());
        return new PostgresStatusListener(settings, props, hub, mapper);
    }

    private static JdbcTemplate jdbc() {
        return new JdbcTemplate(
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }
}
