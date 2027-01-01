package com.suraj.groundly.documentprocessing.service.storage;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.entity.DocumentProcessingHistory;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.enums.DocumentSourceType;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.exception.StorageException;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.repository.ProcessingHistoryRepository;
import com.suraj.groundly.documentprocessing.service.chunker.TextChunk;
import com.suraj.groundly.documentprocessing.service.live.DocumentStatusChange;
import com.suraj.groundly.documentprocessing.service.metadata.MetadataGenerator;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class JpaDocumentStorageService implements DocumentStorageService {

    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final ProcessingHistoryRepository processingHistoryRepository;
    private final MetadataGenerator metadataGenerator;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Override
    @Transactional
    public Document createDocument(ProcessDocumentRequest request) {
        try {
            var document = new Document();
            document.setId(request.documentId());
            document.setFileName(request.fileName());
            document.setContentType(
                    DocumentFormat.fromFileName(request.fileName())
                            .map(DocumentFormat::contentType)
                            .orElse(ApplicationConstants.UNKNOWN_CONTENT_TYPE));
            document.setSource(DocumentSourceType.S3);
            document.setSourceBucket(request.s3Bucket());
            document.setSourceKey(request.s3Key());
            document.setChecksum(request.checksum());
            document.setLanguage(request.language());
            document.setOwnerId(request.ownerId());
            document.setSizeBytes(request.sizeBytes());
            if (request.title() != null && !request.title().isBlank()) {
                document.setMetadata(
                        new HashMap<>(
                                Map.of(
                                        ApplicationConstants.METADATA_TITLE,
                                        request.title().strip())));
            }
            var saved = documentRepository.save(document);
            addHistory(
                    saved, DocumentProcessingStatus.RECEIVED, ApplicationConstants.STATUS_RECEIVED);
            announce(saved);
            return saved;
        } catch (RuntimeException ex) {
            throw new StorageException("Unable to create document record", ex);
        }
    }

    @Override
    public Document getDocument(UUID documentId) {
        return documentRepository
                .findById(documentId)
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    @Override
    public Optional<Document> findDocument(UUID documentId) {
        return documentId == null ? Optional.empty() : documentRepository.findById(documentId);
    }

    @Override
    @Transactional
    public Document updateStatus(UUID documentId, DocumentProcessingStatus status, String message) {
        var document = getDocument(documentId);
        document.setProcessingStatus(status);
        if (status == DocumentProcessingStatus.FAILED) {
            document.setFailureReason(message);
        }
        addHistory(document, status, message);
        return announce(documentRepository.save(document));
    }

    @Override
    @Transactional
    public Document updateReadMetadata(
            UUID documentId, Integer pageCount, Map<String, Object> metadata) {
        var document = getDocument(documentId);
        document.setPageCount(pageCount);
        if (metadata != null && !metadata.isEmpty()) {
            var merged = new HashMap<>(metadata);
            // A title the person gave on upload wins over one read from the file.
            Object given =
                    document.getMetadata() == null
                            ? null
                            : document.getMetadata().get(ApplicationConstants.METADATA_TITLE);
            if (given != null) {
                merged.put(ApplicationConstants.METADATA_TITLE, given);
            }
            document.setMetadata(merged);
        }
        return documentRepository.save(document);
    }

    @Override
    @Transactional
    public Document resetForProcessing(UUID documentId) {
        var document = getDocument(documentId);
        chunkRepository.deleteByDocumentId(documentId);
        document.setProcessingStatus(DocumentProcessingStatus.RECEIVED);
        document.setFailureReason(null);
        document.setChunkCount(0);
        addHistory(
                document, DocumentProcessingStatus.RECEIVED, ApplicationConstants.STATUS_RECEIVED);
        return announce(documentRepository.save(document));
    }

    @Override
    @Transactional
    public void replaceChunks(Document document, List<TextChunk> chunks) {
        try {
            chunkRepository.deleteByDocumentId(document.getId());
            var entities = chunks.stream().map(chunk -> toEntity(document, chunk)).toList();
            chunkRepository.saveAll(entities);
            document.setChunkCount(entities.size());
            documentRepository.save(document);
        } catch (RuntimeException ex) {
            throw new StorageException("Unable to store document chunks", ex);
        }
    }

    private DocumentChunk toEntity(Document document, TextChunk chunk) {
        var metadata = metadataGenerator.generate(document, chunk);
        var entity = new DocumentChunk();
        entity.setDocument(document);
        entity.setChunkOrder(metadata.chunkOrder());
        entity.setContent(chunk.content());
        entity.setChecksum(metadata.chunkChecksum());
        entity.setPageNumber(metadata.pageNumber());
        entity.setSection(metadata.section());
        entity.setTitle(metadata.title());
        entity.setLanguage(metadata.language());
        entity.setSource(metadata.source());
        entity.setParentChunkId(metadata.parentChunkId());
        entity.setMetadata(metadata.metadata());
        return entity;
    }

    /** Tells open progress streams about the new status once the change is saved. */
    private Document announce(Document document) {
        events.publishEvent(DocumentStatusChange.of(document, clock.instant()));
        return document;
    }

    private void addHistory(Document document, DocumentProcessingStatus status, String message) {
        var history = new DocumentProcessingHistory();
        history.setDocument(document);
        history.setStatus(status);
        history.setMessage(message);
        processingHistoryRepository.save(history);
    }
}
