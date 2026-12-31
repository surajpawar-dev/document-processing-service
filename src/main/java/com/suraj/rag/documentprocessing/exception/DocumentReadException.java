package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;

public class DocumentReadException extends ApplicationException {

    public DocumentReadException(String message) {
        super(ErrorCode.DOCUMENT_READ_FAILED, message);
    }

    public DocumentReadException(String message, Throwable cause) {
        super(ErrorCode.DOCUMENT_READ_FAILED, message, cause);
    }
}
