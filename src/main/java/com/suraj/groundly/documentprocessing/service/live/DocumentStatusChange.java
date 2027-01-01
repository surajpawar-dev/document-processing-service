package com.suraj.groundly.documentprocessing.service.live;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * A document's status just changed. It is sent between instances with its owner, so each one can
 * pass it only to the people allowed to see the document.
 */
public record DocumentStatusChange(
        UUID documentId,
        String ownerId,
        String fileName,
        DocumentProcessingStatus status,
        Integer chunkCount,
        String failureReason,
        Instant changedAt) {

    /** Longest failure reason sent, so the change fits in one PostgreSQL notification. */
    static final int MAX_REASON = 500;

    public static DocumentStatusChange of(Document document, Instant changedAt) {
        String reason = document.getFailureReason();
        return new DocumentStatusChange(
                document.getId(),
                document.getOwnerId(),
                document.getFileName(),
                document.getProcessingStatus(),
                document.getChunkCount(),
                reason == null || reason.length() <= MAX_REASON
                        ? reason
                        : reason.substring(0, MAX_REASON),
                changedAt);
    }

    /** What a browser receives: the change without its owner, with how far along it is. */
    public DocumentProgressEvent toProgress() {
        return new DocumentProgressEvent(
                documentId,
                fileName,
                status,
                status == null ? 0 : status.progressPercent(),
                chunkCount,
                failureReason,
                changedAt);
    }
}
