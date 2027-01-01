package com.suraj.groundly.documentprocessing.properties;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings for pushing document progress to open browser tabs as it happens. */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.live-events")
public class LiveEventsProperties {

    /** How a status change reaches the instance that holds a browser's connection. */
    public enum Transport {
        /** {@code POSTGRES} when the database is PostgreSQL, otherwise {@code LOCAL}. */
        AUTO,
        /** Through PostgreSQL NOTIFY, so every instance of the service hears every change. */
        POSTGRES,
        /** Only within this instance. Fine for a single instance. */
        LOCAL
    }

    /** Whether the live progress stream is offered. */
    private boolean enabled = true;

    @NotNull private Transport transport = Transport.AUTO;

    /** PostgreSQL channel the status changes are sent on. */
    @Pattern(regexp = "[a-z_][a-z0-9_]{0,62}") private String channel = "document_status";

    /** How often an idle stream gets a keep-alive line, so proxies do not close it. */
    @NotNull private Duration heartbeat = Duration.ofSeconds(25);

    /** How long one stream stays open. The browser opens a new one after it closes. */
    @NotNull private Duration streamTimeout = Duration.ofMinutes(30);

    /** Most streams this instance keeps open at once. */
    @Min(1) private int maxStreams = 1000;

    /** Most streams one person may keep open at once, such as one per browser tab. */
    @Min(1) private int maxStreamsPerPerson = 5;

    /** How long the PostgreSQL listener waits for a change before checking it should stop. */
    @NotNull private Duration listenTimeout = Duration.ofSeconds(5);

    /** Pause before the PostgreSQL listener connects again after losing its connection. */
    @NotNull private Duration reconnectDelay = Duration.ofSeconds(5);
}
