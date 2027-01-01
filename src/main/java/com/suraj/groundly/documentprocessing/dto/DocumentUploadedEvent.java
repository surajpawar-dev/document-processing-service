package com.suraj.groundly.documentprocessing.dto;

import java.time.Instant;
import java.util.UUID;

/** Message the upload service sends when a file has been stored in S3. */
public record DocumentUploadedEvent(
        UUID documentId,
        String fileName,
        String contentType,
        Long sizeBytes,
        String s3Bucket,
        String s3Key,
        String checksum,
        String language,
        String ownerId,
        Instant uploadedAt,
        String title) {

    public ProcessDocumentRequest toProcessRequest() {
        return new ProcessDocumentRequest(
                fileName,
                s3Bucket,
                s3Key,
                checksum,
                language,
                documentId,
                ownerId,
                sizeBytes,
                title);
    }
}
