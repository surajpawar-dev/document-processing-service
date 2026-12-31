package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;

public class StorageException extends ApplicationException {

    public StorageException(String message, Throwable cause) {
        super(ErrorCode.STORAGE_FAILED, message, cause);
    }
}
