package com.suraj.groundly.documentprocessing.service.live;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Listens for status changes from every instance on the PostgreSQL channel and passes them to this
 * instance's streams. It keeps one connection of its own, outside the connection pool, and connects
 * again after losing it.
 */
@Slf4j
@Component
public class PostgresStatusListener implements SmartLifecycle {

    private static final String LISTENER_THREAD = "document-status-listener";

    private final LiveEventsProperties properties;
    private final DataSourceProperties dataSource;
    private final DocumentEventHub hub;
    private final ObjectMapper mapper;
    private volatile boolean running;
    private volatile boolean listening;
    private Thread thread;

    public PostgresStatusListener(
            LiveEventsProperties properties,
            DataSourceProperties dataSource,
            DocumentEventHub hub,
            ObjectMapper mapper) {
        this.properties = properties;
        this.dataSource = dataSource;
        this.hub = hub;
        this.mapper = mapper;
    }

    @Override
    public synchronized void start() {
        if (running || !LiveTransport.usesPostgres(properties, dataSource.getUrl())) {
            return;
        }
        running = true;
        thread = Thread.ofPlatform().name(LISTENER_THREAD).daemon().start(this::listenUntilStopped);
    }

    @Override
    public void stop() {
        Thread current;
        synchronized (this) {
            running = false;
            current = thread;
            thread = null;
        }
        if (current != null) {
            current.interrupt();
            try {
                current.join(properties.getListenTimeout().plusSeconds(1).toMillis());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Whether the listener is connected and hearing changes right now. */
    public boolean isListening() {
        return listening;
    }

    private void listenUntilStopped() {
        while (running) {
            try (Connection connection = connect()) {
                listen(connection);
            } catch (SQLException ex) {
                if (running) {
                    log.warn(
                            "Live progress listener lost its database connection; retrying in {}",
                            properties.getReconnectDelay(),
                            ex);
                }
            } finally {
                listening = false;
            }
            pause(properties.getReconnectDelay());
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(
                dataSource.determineUrl(),
                dataSource.determineUsername(),
                dataSource.determinePassword());
    }

    private void listen(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            // The channel name is checked against a strict pattern when the settings load.
            statement.execute("LISTEN " + properties.getChannel());
        }
        var notifications = connection.unwrap(PGConnection.class);
        int waitMillis = Math.toIntExact(properties.getListenTimeout().toMillis());
        listening = true;
        log.info("Live progress listener is listening channel={}", properties.getChannel());
        while (running) {
            PGNotification[] received = notifications.getNotifications(waitMillis);
            if (received != null) {
                for (PGNotification notification : received) {
                    dispatch(notification.getParameter());
                }
            }
        }
    }

    void dispatch(String payload) {
        try {
            hub.publish(mapper.readValue(payload, DocumentStatusChange.class));
        } catch (JsonProcessingException ex) {
            log.warn("Ignoring a status change that could not be read", ex);
        }
    }

    private void pause(Duration delay) {
        if (!running) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }
}
