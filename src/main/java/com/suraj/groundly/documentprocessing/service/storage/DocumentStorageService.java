package com.suraj.groundly.documentprocessing.service.storage;

import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.service.chunker.TextChunk;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface DocumentStorageService {

    Document createDocument(ProcessDocumentRequest request);

    Document getDocument(UUID documentId);

    Optional<Document> findDocument(UUID documentId);

    Document updateStatus(UUID documentId, DocumentProcessingStatus status, String message);

    Document updateReadMetadata(UUID documentId, Integer pageCount, Map<String, Object> metadata);

    Document resetForProcessing(UUID documentId);

    void replaceChunks(Document document, List<TextChunk> chunks);
}
