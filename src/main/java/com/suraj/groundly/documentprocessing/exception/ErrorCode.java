package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApiErrorCode;
import org.springframework.http.HttpStatus;

/** Errors this service returns, each with its HTTP status and title. */
public enum ErrorCode implements ApiErrorCode {
    DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Document not found"),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "Validation failed"),
    DOCUMENT_READ_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "Document could not be read"),
    CLEANING_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "Document text could not be cleaned"),
    CHUNKING_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "Document text could not be split"),
    STORAGE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Document could not be saved"),
    EVENT_PUBLISH_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "Event could not be sent"),
    DOCUMENT_BUSY(HttpStatus.CONFLICT, "Document is still being processed"),
    COLLECTION_NOT_FOUND(HttpStatus.NOT_FOUND, "Collection not found"),
    COLLECTION_READ_ONLY(HttpStatus.FORBIDDEN, "This collection is shared with you to read only"),
    COLLECTION_NAME_TAKEN(HttpStatus.CONFLICT, "A collection with this name already exists"),
    LIVE_EVENTS_OFF(HttpStatus.NOT_FOUND, "Live progress is turned off"),
    TOO_MANY_LIVE_STREAMS(HttpStatus.TOO_MANY_REQUESTS, "Too many live progress streams are open"),
    SIGN_IN_REQUIRED(HttpStatus.FORBIDDEN, "Sign in as yourself to manage your data");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }
}
