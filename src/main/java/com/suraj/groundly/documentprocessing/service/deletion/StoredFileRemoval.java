package com.suraj.groundly.documentprocessing.service.deletion;

import java.util.UUID;

/**
 * Raised inside the delete transaction, and handled once it commits, so the stored file is only
 * removed after the document is really gone.
 */
public record StoredFileRemoval(UUID documentId, String bucket, String key) {}
