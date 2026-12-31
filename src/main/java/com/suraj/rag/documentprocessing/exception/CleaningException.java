package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;

public class CleaningException extends ApplicationException {

    public CleaningException(String message, Throwable cause) {
        super(ErrorCode.CLEANING_FAILED, message, cause);
    }
}
