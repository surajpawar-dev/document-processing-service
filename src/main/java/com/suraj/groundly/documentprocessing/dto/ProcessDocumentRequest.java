package com.suraj.groundly.documentprocessing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Request to process a stored document.
 *
 * @param documentId optional id to use for the document. The upload service passes its file id so
 *     the same id is used by every service. When missing, a new id is generated.
 * @param ownerId who the document belongs to. Only another service can name the owner; for a
 *     signed-in person the owner is always that person.
 * @param title optional name the person gave the document; shown in place of the file name.
 */
public record ProcessDocumentRequest(
        @NotBlank @Size(max = 255) String fileName,
        @NotBlank @Size(max = 512) String s3Bucket,
        @NotBlank @Size(max = 1024) String s3Key,
        @NotBlank @Size(max = 128) String checksum,
        @Size(max = 32) String language,
        UUID documentId,
        @Size(max = 255) String ownerId,
        @PositiveOrZero Long sizeBytes,
        @Size(max = 255) String title) {

    public ProcessDocumentRequest(
            String fileName, String s3Bucket, String s3Key, String checksum, String language) {
        this(fileName, s3Bucket, s3Key, checksum, language, null, null, null, null);
    }

    public ProcessDocumentRequest(
            String fileName,
            String s3Bucket,
            String s3Key,
            String checksum,
            String language,
            UUID documentId,
            String ownerId) {
        this(fileName, s3Bucket, s3Key, checksum, language, documentId, ownerId, null, null);
    }

    public ProcessDocumentRequest(
            String fileName,
            String s3Bucket,
            String s3Key,
            String checksum,
            String language,
            UUID documentId,
            String ownerId,
            Long sizeBytes) {
        this(fileName, s3Bucket, s3Key, checksum, language, documentId, ownerId, sizeBytes, null);
    }

    public ProcessDocumentRequest withOwner(String owner) {
        return new ProcessDocumentRequest(
                fileName, s3Bucket, s3Key, checksum, language, documentId, owner, sizeBytes, title);
    }
}
