package com.suraj.rag.documentprocessing.exception;

import com.suraj.rag.documentprocessing.platform.error.ApplicationException;
import java.util.UUID;

/** A teammate tried to change a collection that was shared with them to read only. */
public class CollectionReadOnlyException extends ApplicationException {

    public CollectionReadOnlyException(UUID collectionId) {
        super(
                ErrorCode.COLLECTION_READ_ONLY,
                "Collection " + collectionId + " is shared with you to read only");
    }
}
