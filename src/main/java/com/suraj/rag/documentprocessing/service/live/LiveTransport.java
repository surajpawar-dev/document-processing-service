package com.suraj.rag.documentprocessing.service.live;

import com.suraj.rag.documentprocessing.properties.LiveEventsProperties;
import com.suraj.rag.documentprocessing.properties.LiveEventsProperties.Transport;

/** Decides whether status changes travel between instances through PostgreSQL. */
final class LiveTransport {

    static final String POSTGRES_URL_PREFIX = "jdbc:postgresql:";

    private LiveTransport() {}

    static boolean usesPostgres(LiveEventsProperties properties, String databaseUrl) {
        if (!properties.isEnabled() || properties.getTransport() == Transport.LOCAL) {
            return false;
        }
        return properties.getTransport() == Transport.POSTGRES
                || (databaseUrl != null && databaseUrl.startsWith(POSTGRES_URL_PREFIX));
    }
}
