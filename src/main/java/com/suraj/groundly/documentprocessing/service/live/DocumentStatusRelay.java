package com.suraj.groundly.documentprocessing.service.live;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends each status change on once it is saved. With PostgreSQL the change goes out as a NOTIFY, so
 * the instance holding a browser's stream hears it even when another instance did the work;
 * otherwise it goes straight to this instance's streams. A failure here is logged and never stops
 * the document from being processed.
 */
@Slf4j
@Component
public class DocumentStatusRelay {

    static final String NOTIFY_SQL = "select pg_notify(?, ?)";

    private final DocumentEventHub hub;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final LiveEventsProperties properties;
    private final boolean viaPostgres;

    public DocumentStatusRelay(
            DocumentEventHub hub,
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            LiveEventsProperties properties,
            @Value("${spring.datasource.url:}") String databaseUrl) {
        this.hub = hub;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.properties = properties;
        this.viaPostgres = LiveTransport.usesPostgres(properties, databaseUrl);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onChange(DocumentStatusChange change) {
        if (!properties.isEnabled()) {
            return;
        }
        if (!viaPostgres) {
            hub.publish(change);
            return;
        }
        try {
            jdbc.queryForList(
                    NOTIFY_SQL, properties.getChannel(), mapper.writeValueAsString(change));
        } catch (JsonProcessingException | DataAccessException ex) {
            log.warn(
                    "Could not share a status change with other instances documentId={} status={}",
                    change.documentId(),
                    change.status(),
                    ex);
            hub.publish(change);
        }
    }
}
