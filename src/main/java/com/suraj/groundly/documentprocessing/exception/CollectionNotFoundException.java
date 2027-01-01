package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

public class CollectionNotFoundException extends ApplicationException {

    public CollectionNotFoundException(UUID collectionId) {
        super(ErrorCode.COLLECTION_NOT_FOUND, "Collection not found: " + collectionId);
    }
}
