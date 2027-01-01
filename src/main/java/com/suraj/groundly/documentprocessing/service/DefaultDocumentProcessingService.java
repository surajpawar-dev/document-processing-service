package com.suraj.groundly.documentprocessing.service;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.ChunkResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.mapper.DocumentMapper;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import com.suraj.groundly.documentprocessing.service.version.DocumentVersionService;
import com.suraj.groundly.documentprocessing.validation.DocumentRequestValidator;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultDocumentProcessingService implements DocumentProcessingService {

    /** Matches the size of the failure_reason and history message columns. */
    private static final int MAX_REASON_LENGTH = 2048;

    private static final Logger log =
            LoggerFactory.getLogger(DefaultDocumentProcessingService.class);

    private final DocumentStorageService storageService;
    private final ChunkRepository chunkRepository;
    private final DocumentRepository documentRepository;
    private final DocumentMapper documentMapper;
    private final DocumentRequestValidator requestValidator;
    private final DocumentProcessingWorker documentProcessingWorker;
    private final Caller caller;
    private final DocumentAccess documentAccess;
    private final DocumentVersionService documentVersions;

    @Override
    public DocumentResponse process(ProcessDocumentRequest submitted) {
        requestValidator.validate(submitted);
        var request = submitted.withOwner(caller.ownerScope().orElse(submitted.ownerId()));
        var existing = storageService.findDocument(request.documentId());
        if (existing.isPresent()) {
            var document = existing.get();
            if (!caller.canSee(document.getOwnerId())) {
                throw new DocumentNotFoundException(document.getId());
            }
            if (document.getProcessingStatus() == DocumentProcessingStatus.FAILED) {
                log.info("Retrying failed document documentId={}", document.getId());
                return restart(document.getId());
            }
            log.info(
                    "Document already accepted, ignoring duplicate request documentId={} status={}",
                    document.getId(),
                    document.getProcessingStatus());
            return documentMapper.toResponse(document);
        }
        var document = storageService.createDocument(request);
        log.info("Document processing accepted documentId={}", document.getId());
        documentProcessingWorker.processAsync(document.getId(), request);
        return documentMapper.toResponse(document);
    }

    @Override
    public DocumentResponse getDocument(UUID documentId) {
        return documentMapper.toResponse(readableDocument(documentId));
    }

    @Override
    public PagedResponse<DocumentResponse> listDocuments(Pageable pageable) {
        var documents =
                caller.ownerScope()
                        .map(owner -> documentRepository.findLatestByOwnerId(owner, pageable))
                        .orElseGet(() -> documentRepository.findLatest(pageable));
        return PagedResponse.from(documents.map(documentMapper::toResponse));
    }

    @Override
    public DocumentStatusResponse getStatus(UUID documentId) {
        return documentMapper.toStatusResponse(readableDocument(documentId));
    }

    @Override
    public PagedResponse<ChunkResponse> getChunks(UUID documentId, Pageable pageable) {
        String ownerId = readableDocument(documentId).getOwnerId();
        var chunks =
                chunkRepository
                        .findByDocumentId(documentId, pageable)
                        .map(chunk -> documentMapper.toChunkResponse(chunk, ownerId));
        return PagedResponse.from(chunks);
    }

    @Override
    public PagedResponse<ChunkResponse> getPageChunks(
            UUID documentId, int pageNumber, Pageable pageable) {
        String ownerId = readableDocument(documentId).getOwnerId();
        var chunks =
                chunkRepository
                        .findByDocumentIdAndPageNumber(documentId, pageNumber, pageable)
                        .map(chunk -> documentMapper.toChunkResponse(chunk, ownerId));
        return PagedResponse.from(chunks);
    }

    @Override
    public DocumentResponse reprocess(UUID documentId) {
        DocumentVersionService.requireNotSuperseded(visibleDocument(documentId));
        return restart(documentId);
    }

    private DocumentResponse restart(UUID documentId) {
        var document = storageService.resetForProcessing(documentId);
        var request =
                new ProcessDocumentRequest(
                        document.getFileName(),
                        document.getSourceBucket(),
                        document.getSourceKey(),
                        document.getChecksum(),
                        document.getLanguage(),
                        document.getId(),
                        document.getOwnerId(),
                        document.getSizeBytes());
        log.info("Document reprocessing accepted documentId={}", document.getId());
        documentProcessingWorker.processAsync(document.getId(), request);
        return documentMapper.toResponse(document);
    }

    /**
     * A document the caller may read, their own or one shared with them through a collection.
     * Anyone else's document is reported as not found, so ids cannot be probed.
     */
    private Document readableDocument(UUID documentId) {
        Document document = storageService.getDocument(documentId);
        if (!documentAccess.canRead(document)) {
            throw new DocumentNotFoundException(documentId);
        }
        return document;
    }

    /** A document the caller owns, or may see all of; a shared one is only for reading. */
    private Document visibleDocument(UUID documentId) {
        Document document = storageService.getDocument(documentId);
        if (!caller.canSee(document.getOwnerId())) {
            throw new DocumentNotFoundException(documentId);
        }
        return document;
    }

    @Override
    public void markIndexed(UUID documentId) {
        var document = storageService.findDocument(documentId);
        if (document.isEmpty()) {
            log.warn("Embedding event for unknown document ignored documentId={}", documentId);
            return;
        }
        var status = document.get().getProcessingStatus();
        if (status != DocumentProcessingStatus.READY) {
            log.info(
                    "Embedding event ignored because document is not READY documentId={} status={}",
                    documentId,
                    status);
            return;
        }
        storageService.updateStatus(
                documentId, DocumentProcessingStatus.INDEXED, ApplicationConstants.STATUS_INDEXED);
        log.info("Document indexed documentId={}", documentId);
        documentVersions.supersedeOlder(documentId);
    }

    @Override
    public void markEmbeddingFailed(UUID documentId, String reason) {
        var document = storageService.findDocument(documentId);
        if (document.isEmpty()) {
            log.warn("Embedding failure for unknown document ignored documentId={}", documentId);
            return;
        }
        var status = document.get().getProcessingStatus();
        if (status != DocumentProcessingStatus.READY) {
            log.info(
                    "Embedding failure ignored because document is not READY documentId={} status={}",
                    documentId,
                    status);
            return;
        }
        var message = ApplicationConstants.STATUS_EMBEDDING_FAILED;
        if (reason != null && !reason.isBlank()) {
            message = message + ": " + reason;
        }
        if (message.length() > MAX_REASON_LENGTH) {
            message = message.substring(0, MAX_REASON_LENGTH);
        }
        storageService.updateStatus(documentId, DocumentProcessingStatus.FAILED, message);
        log.warn("Document embedding failed documentId={} reason={}", documentId, reason);
    }
}
