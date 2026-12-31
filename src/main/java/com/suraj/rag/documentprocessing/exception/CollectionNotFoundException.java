package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

public class CollectionNotFoundException extends ApplicationException {

    public CollectionNotFoundException(UUID collectionId) {
        super(ErrorCode.COLLECTION_NOT_FOUND, "Collection not found: " + collectionId);
    }
}
