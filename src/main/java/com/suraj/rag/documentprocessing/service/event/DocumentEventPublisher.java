package com.suraj.rag.documentprocessing.service.event;

import com.suraj.rag.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.rag.documentprocessing.dto.DocumentReadyEvent;

public interface DocumentEventPublisher {

    void publishDocumentReady(DocumentReadyEvent event);

    /** Announces a deleted document, so its vectors are removed from the search index. */
    void publishDocumentDeleted(DocumentDeletedEvent event);
}
