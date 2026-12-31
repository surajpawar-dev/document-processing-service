package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

public class DocumentBusyException extends ApplicationException {

    public DocumentBusyException(UUID documentId) {
        super(
                ErrorCode.DOCUMENT_BUSY,
                "Document is still being processed and cannot be deleted yet: " + documentId);
    }
}
