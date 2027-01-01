package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.service.live.DocumentEventHub;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** A live stream of the caller's document progress, sent as server-sent events. */
@RestController
@RequestMapping(ApplicationConstants.DOCUMENTS)
@RequiredArgsConstructor
public class DocumentEventsController {

    static final String NO_PROXY_BUFFERING = "X-Accel-Buffering";

    private final DocumentEventHub hub;
    private final Caller caller;

    @GetMapping(
            path = ApplicationConstants.DOCUMENT_EVENTS,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(HttpServletResponse response) {
        response.setHeader(NO_PROXY_BUFFERING, "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return hub.subscribe(caller.id(), caller.ownerScope());
    }
}
