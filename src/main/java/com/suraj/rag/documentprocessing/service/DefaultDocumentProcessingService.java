package com.suraj.rag.documentprocessing.service;

import com.suraj.rag.documentprocessing.constants.ApplicationConstants;
import com.suraj.rag.documentprocessing.dto.ChunkResponse;
import com.suraj.rag.documentprocessing.dto.DocumentResponse;
import com.suraj.rag.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.rag.documentprocessing.dto.PagedResponse;
import com.suraj.rag.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.rag.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.rag.documentprocessing.mapper.DocumentMapper;
import com.suraj.rag.documentprocessing.repository.ChunkRepository;
import com.suraj.rag.documentprocessing.service.storage.DocumentStorageService;
import com.suraj.rag.documentprocessing.validation.PdfDocumentRequestValidator;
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
    private final DocumentMapper documentMapper;
    private final PdfDocumentRequestValidator requestValidator;
    private final DocumentProcessingWorker documentProcessingWorker;

    @Override
    public DocumentResponse process(ProcessDocumentRequest request) {
        requestValidator.validate(request);
        var existing = storageService.findDocument(request.documentId());
        if (existing.isPresent()) {
            var document = existing.get();
            if (document.getProcessingStatus() == DocumentProcessingStatus.FAILED) {
                log.info("Retrying failed document documentId={}", document.getId());
                return reprocess(document.getId());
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
        return documentMapper.toResponse(storageService.getDocument(documentId));
    }

    @Override
    public DocumentStatusResponse getStatus(UUID documentId) {
        return documentMapper.toStatusResponse(storageService.getDocument(documentId));
    }

    @Override
    public PagedResponse<ChunkResponse> getChunks(UUID documentId, Pageable pageable) {
        storageService.getDocument(documentId);
        var chunks =
                chunkRepository
                        .findByDocumentId(documentId, pageable)
                        .map(documentMapper::toChunkResponse);
        return PagedResponse.from(chunks);
    }

    @Override
    public DocumentResponse reprocess(UUID documentId) {
        var document = storageService.resetForProcessing(documentId);
        var request =
                new ProcessDocumentRequest(
                        document.getFileName(),
                        document.getSourceBucket(),
                        document.getSourceKey(),
                        document.getChecksum(),
                        document.getLanguage(),
                        document.getId());
        log.info("Document reprocessing accepted documentId={}", document.getId());
        documentProcessingWorker.processAsync(document.getId(), request);
        return documentMapper.toResponse(document);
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
