package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;

public class EventPublishException extends ApplicationException {

    public EventPublishException(String message) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message);
    }

    public EventPublishException(String message, Throwable cause) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message, cause);
    }
}
