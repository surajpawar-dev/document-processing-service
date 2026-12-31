package com.suraj.rag.documentprocessing.service.deletion;

import java.util.UUID;

/** Removes a document from the database, the search index and file storage. */
public interface DocumentDeletionService {

    /**
     * Deletes a document the caller owns. A document still being processed cannot be deleted.
     *
     * @throws com.suraj.rag.documentprocessing.exception.DocumentNotFoundException when it does not
     *     exist or the caller does not own it
     * @throws com.suraj.rag.documentprocessing.exception.DocumentBusyException while it is being
     *     processed
     */
    void delete(UUID documentId);
}
