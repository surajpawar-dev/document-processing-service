package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;

public class DocumentReadException extends ApplicationException {

    public DocumentReadException(String message) {
        super(ErrorCode.DOCUMENT_READ_FAILED, message);
    }

    public DocumentReadException(String message, Throwable cause) {
        super(ErrorCode.DOCUMENT_READ_FAILED, message, cause);
    }
}
