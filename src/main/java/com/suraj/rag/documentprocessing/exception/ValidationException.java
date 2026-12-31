package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;

public class ValidationException extends ApplicationException {

    public ValidationException(String message) {
        super(ErrorCode.INVALID_REQUEST, message);
    }
}
