package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;

public class ChunkingException extends ApplicationException {

    public ChunkingException(String message) {
        super(ErrorCode.CHUNKING_FAILED, message);
    }

    public ChunkingException(String message, Throwable cause) {
        super(ErrorCode.CHUNKING_FAILED, message, cause);
    }
}
