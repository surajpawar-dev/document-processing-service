package com.suraj.groundly.documentprocessing.service;

import com.suraj.groundly.documentprocessing.dto.ChunkResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface DocumentProcessingService {

    DocumentResponse process(ProcessDocumentRequest request);

    DocumentResponse getDocument(UUID documentId);

    /** The caller's documents, or every document for a caller who may see them all. */
    PagedResponse<DocumentResponse> listDocuments(Pageable pageable);

    DocumentStatusResponse getStatus(UUID documentId);

    PagedResponse<ChunkResponse> getChunks(UUID documentId, Pageable pageable);

    /** The chunks found on one page of a document, for showing a cited page. */
    PagedResponse<ChunkResponse> getPageChunks(UUID documentId, int pageNumber, Pageable pageable);

    DocumentResponse reprocess(UUID documentId);

    /** Marks a READY document as INDEXED once its embeddings are stored. */
    void markIndexed(UUID documentId);

    /**
     * Marks a READY document as FAILED when the embedding service gave up on it, so it does not
     * stay READY forever. Reprocessing the document starts the pipeline again.
     */
    void markEmbeddingFailed(UUID documentId, String reason);
}
