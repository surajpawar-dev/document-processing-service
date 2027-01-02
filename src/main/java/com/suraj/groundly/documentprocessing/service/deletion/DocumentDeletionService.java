package com.suraj.groundly.documentprocessing.service.deletion;

import java.util.UUID;

/** Removes a document from the database, the search index and file storage. */
public interface DocumentDeletionService {

    /**
     * Deletes a document the caller owns. A document still being processed cannot be deleted.
     *
     * @throws com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException when it
     *     does not exist or the caller does not own it
     * @throws com.suraj.groundly.documentprocessing.exception.DocumentBusyException while it is
     *     being processed
     */
    void delete(UUID documentId);

    /**
     * Deletes every document the person owns that is not being processed right now, with its
     * versions, passages, vectors and file.
     *
     * @return how many documents are still being processed and were left for a later try
     */
    int deleteAllOwnedBy(String ownerId);
}
