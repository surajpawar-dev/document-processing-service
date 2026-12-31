package com.suraj.rag.documentprocessing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.rag.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.rag.documentprocessing.entity.Document;
import com.suraj.rag.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.rag.documentprocessing.mapper.DocumentMapper;
import com.suraj.rag.documentprocessing.repository.ChunkRepository;
import com.suraj.rag.documentprocessing.service.storage.DocumentStorageService;
import com.suraj.rag.documentprocessing.validation.PdfDocumentRequestValidator;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DefaultDocumentProcessingServiceTest {

    private static final String CHECKSUM = "a".repeat(64);

    private final DocumentStorageService storageService = mock(DocumentStorageService.class);
    private final DocumentProcessingWorker worker = mock(DocumentProcessingWorker.class);
    private final DefaultDocumentProcessingService service =
            new DefaultDocumentProcessingService(
                    storageService,
                    mock(ChunkRepository.class),
                    new DocumentMapper(),
                    new PdfDocumentRequestValidator(),
                    worker);

    @Test
    void createsDocumentWithTheIdFromTheUploadService() {
        var documentId = UUID.randomUUID();
        var request = request(documentId);
        when(storageService.findDocument(documentId)).thenReturn(Optional.empty());
        when(storageService.createDocument(request))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        var response = service.process(request);

        assertThat(response.id()).isEqualTo(documentId);
        verify(worker).processAsync(eq(documentId), eq(request));
    }

    @Test
    void ignoresDuplicateRequestForDocumentAlreadyAccepted() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        var response = service.process(request(documentId));

        assertThat(response.processingStatus()).isEqualTo(DocumentProcessingStatus.READY);
        verify(storageService, never()).createDocument(any());
        verify(worker, never()).processAsync(any(), any());
    }

    @Test
    void retriesDocumentThatFailedBefore() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.FAILED)));
        when(storageService.resetForProcessing(documentId))
                .thenReturn(document(documentId, DocumentProcessingStatus.RECEIVED));

        service.process(request(documentId));

        verify(worker).processAsync(eq(documentId), any());
    }

    @Test
    void marksReadyDocumentIndexed() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        service.markIndexed(documentId);

        verify(storageService)
                .updateStatus(eq(documentId), eq(DocumentProcessingStatus.INDEXED), any());
    }

    @Test
    void doesNotMarkDocumentIndexedWhileItIsBeingReprocessed() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.CHUNKING)));

        service.markIndexed(documentId);

        verify(storageService, never()).updateStatus(any(), any(), any());
    }

    @Test
    void marksReadyDocumentFailedWhenEmbeddingGivesUp() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.READY)));

        service.markEmbeddingFailed(documentId, "Ollama unreachable");

        verify(storageService)
                .updateStatus(
                        documentId,
                        DocumentProcessingStatus.FAILED,
                        "Embedding failed: Ollama unreachable");
    }

    @Test
    void ignoresEmbeddingFailureForDocumentThatIsNotReady() {
        var documentId = UUID.randomUUID();
        when(storageService.findDocument(documentId))
                .thenReturn(Optional.of(document(documentId, DocumentProcessingStatus.INDEXED)));

        service.markEmbeddingFailed(documentId, "late failure");

        verify(storageService, never()).updateStatus(any(), any(), any());
    }

    private ProcessDocumentRequest request(UUID documentId) {
        return new ProcessDocumentRequest(
                "contract.pdf", "documents", "uploads/contract.pdf", CHECKSUM, "en", documentId);
    }

    private Document document(UUID id, DocumentProcessingStatus status) {
        var document = new Document();
        document.setId(id);
        document.setFileName("contract.pdf");
        document.setSourceBucket("documents");
        document.setSourceKey("uploads/contract.pdf");
        document.setChecksum(CHECKSUM);
        document.setProcessingStatus(status);
        return document;
    }
}
