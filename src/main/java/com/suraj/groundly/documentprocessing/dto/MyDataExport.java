package com.suraj.groundly.documentprocessing.dto;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What this service keeps about one person, for "download my data": their documents' details and
 * their collections. The files themselves are downloaded one by one from the library.
 */
public record MyDataExport(
        Instant exportedAt, List<DocumentEntry> documents, List<CollectionEntry> collections) {

    public record DocumentEntry(
            UUID id,
            String fileName,
            String contentType,
            Long sizeBytes,
            String status,
            Integer pageCount,
            Integer chunkCount,
            int versionNumber,
            Instant createdAt) {

        public static DocumentEntry from(Document document) {
            return new DocumentEntry(
                    document.getId(),
                    document.getFileName(),
                    document.getContentType(),
                    document.getSizeBytes(),
                    document.getProcessingStatus().name(),
                    document.getPageCount(),
                    document.getChunkCount(),
                    document.getVersionNumber(),
                    document.getCreatedAt());
        }
    }

    public record CollectionEntry(
            UUID id,
            String name,
            String description,
            Set<UUID> documentIds,
            Set<String> sharedWith,
            Instant createdAt) {

        public static CollectionEntry from(DocumentCollection collection) {
            return new CollectionEntry(
                    collection.getId(),
                    collection.getName(),
                    collection.getDescription(),
                    Set.copyOf(collection.getDocumentIds()),
                    Set.copyOf(collection.getSharedWith()),
                    collection.getCreatedAt());
        }
    }
}
