package com.suraj.groundly.documentprocessing.dto;

import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * One version of a document.
 *
 * @param current whether answers come from this version now
 * @param supersededAt when a newer version replaced it; empty for the current one and for a newer
 *     version still being processed
 */
public record DocumentVersionResponse(
        UUID id,
        int versionNumber,
        String fileName,
        DocumentProcessingStatus processingStatus,
        boolean current,
        Integer pageCount,
        Long sizeBytes,
        Instant createdAt,
        Instant supersededAt) {}
