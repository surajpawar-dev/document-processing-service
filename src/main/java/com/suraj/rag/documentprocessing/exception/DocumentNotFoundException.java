package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

public class DocumentNotFoundException extends ApplicationException {

    public DocumentNotFoundException(UUID documentId) {
        super(ErrorCode.DOCUMENT_NOT_FOUND, "Document not found: " + documentId);
    }
}
