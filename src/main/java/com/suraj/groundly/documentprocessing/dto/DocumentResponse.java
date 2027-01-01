package com.suraj.groundly.documentprocessing.dto;

import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.enums.DocumentSourceType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DocumentResponse(
        UUID id,
        String fileName,
        String contentType,
        DocumentSourceType source,
        String sourceBucket,
        String sourceKey,
        String checksum,
        DocumentProcessingStatus processingStatus,
        String language,
        Integer pageCount,
        Integer chunkCount,
        String failureReason,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        String ownerId,
        int versionNumber) {}
