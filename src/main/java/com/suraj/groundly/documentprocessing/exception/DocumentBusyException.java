package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

public class DocumentBusyException extends ApplicationException {

    public DocumentBusyException(UUID documentId) {
        super(
                ErrorCode.DOCUMENT_BUSY,
                "Document is still being processed and cannot be deleted yet: " + documentId);
    }
}
