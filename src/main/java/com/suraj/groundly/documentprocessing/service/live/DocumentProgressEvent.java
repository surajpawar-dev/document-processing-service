package com.suraj.groundly.documentprocessing.service.live;

import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import java.time.Instant;
import java.util.UUID;

/** One progress update on the live stream. */
public record DocumentProgressEvent(
        UUID documentId,
        String fileName,
        DocumentProcessingStatus status,
        int progress,
        Integer chunkCount,
        String failureReason,
        Instant changedAt) {}
