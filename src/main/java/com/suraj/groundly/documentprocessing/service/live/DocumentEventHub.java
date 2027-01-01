package com.suraj.groundly.documentprocessing.service.live;

import com.suraj.groundly.documentprocessing.exception.ErrorCode;
import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;
import com.suraj.groundly.documentprocessing.properties.LiveEventsProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The open live progress streams on this instance. Each stream belongs to one person, who hears
 * only about their own documents; a caller that may see every document hears about all of them.
 * Updates are written on one sender thread, so each stream gets them in order and a slow browser
 * never holds up the document pipeline.
 */
@Slf4j
@Component
public class DocumentEventHub implements DisposableBean {

    static final String STATUS_EVENT = "status";
    static final String READY_EVENT = "ready";
    static final String KEEP_ALIVE = "keep-alive";
    static final String STREAMS_METRIC = "documents.live.streams";
    private static final String SENDER_THREAD = "document-events-sender";

    private final LiveEventsProperties properties;
    private final Set<Stream> streams = ConcurrentHashMap.newKeySet();
    private final ExecutorService sender =
            Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().name(SENDER_THREAD).daemon().factory());

    public DocumentEventHub(LiveEventsProperties properties, MeterRegistry meterRegistry) {
        this.properties = properties;
        meterRegistry.gauge(STREAMS_METRIC, streams, Set::size);
    }

    /**
     * Opens a stream for a caller who may see one owner's documents, or every document when the
     * scope is empty. The per-person limit counts streams by caller, so admins each get their own.
     */
    public SseEmitter subscribe(Optional<String> callerId, Optional<String> ownerScope) {
        if (!properties.isEnabled()) {
            throw new ApplicationException(
                    ErrorCode.LIVE_EVENTS_OFF, ErrorCode.LIVE_EVENTS_OFF.title());
        }
        var stream =
                new Stream(
                        new SseEmitter(properties.getStreamTimeout().toMillis()),
                        callerId.orElse(null),
                        ownerScope.orElse(null));
        register(stream);
        stream.emitter().onCompletion(() -> streams.remove(stream));
        stream.emitter().onTimeout(() -> streams.remove(stream));
        stream.emitter().onError(error -> streams.remove(stream));
        submit(() -> send(stream, SseEmitter.event().name(READY_EVENT).data(READY_EVENT)));
        return stream.emitter();
    }

    /** Passes a change to every open stream allowed to see that document. */
    public void publish(DocumentStatusChange change) {
        submit(
                () -> {
                    var progress = change.toProgress();
                    for (Stream stream : streams) {
                        if (stream.sees(change.ownerId())) {
                            send(
                                    stream,
                                    SseEmitter.event()
                                            .name(STATUS_EVENT)
                                            .id(change.documentId() + ":" + change.status())
                                            .data(progress, MediaType.APPLICATION_JSON));
                        }
                    }
                });
    }

    /** Keeps idle streams open through proxies that close quiet connections. */
    @Scheduled(
            fixedDelayString = "${app.live-events.heartbeat:PT25S}",
            initialDelayString = "${app.live-events.heartbeat:PT25S}")
    public void keepAlive() {
        submit(
                () -> {
                    for (Stream stream : streams) {
                        send(stream, SseEmitter.event().comment(KEEP_ALIVE));
                    }
                });
    }

    public int openStreams() {
        return streams.size();
    }

    @Override
    public void destroy() {
        sender.shutdownNow();
        streams.forEach(stream -> stream.emitter().complete());
        streams.clear();
    }

    private synchronized void register(Stream stream) {
        if (streams.size() >= properties.getMaxStreams()) {
            throw tooMany("This server has too many live progress streams open");
        }
        long mine = streams.stream().filter(open -> open.sameCaller(stream)).count();
        if (mine >= properties.getMaxStreamsPerPerson()) {
            throw tooMany(
                    "You have too many live progress streams open; close a tab and try again");
        }
        streams.add(stream);
    }

    private void submit(Runnable task) {
        try {
            sender.execute(task);
        } catch (RejectedExecutionException ex) {
            log.debug("Live progress sender has stopped");
        }
    }

    private void send(Stream stream, SseEmitter.SseEventBuilder event) {
        try {
            stream.emitter().send(event);
        } catch (IOException | IllegalStateException ex) {
            // The browser went away; drop its stream.
            streams.remove(stream);
            stream.emitter().complete();
        }
    }

    private static ApplicationException tooMany(String detail) {
        return new ApplicationException(ErrorCode.TOO_MANY_LIVE_STREAMS, detail);
    }

    /**
     * One browser's stream: who opened it ({@code null} while login is off) and whose documents it
     * may hear about ({@code null}: all).
     */
    record Stream(SseEmitter emitter, String callerId, String ownerScope) {

        boolean sees(String ownerId) {
            return ownerScope == null || ownerScope.equals(ownerId);
        }

        boolean sameCaller(Stream other) {
            return ownerScope == null
                    ? other.ownerScope == null
                    : ownerScope.equals(other.ownerScope);
        }
    }
}
