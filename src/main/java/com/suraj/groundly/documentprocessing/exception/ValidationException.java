package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;

public class ValidationException extends ApplicationException {

    public ValidationException(String message) {
        super(ErrorCode.INVALID_REQUEST, message);
    }
}
