package com.suraj.groundly.documentprocessing.service.event;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;

public interface DocumentEventPublisher {

    void publishDocumentReady(DocumentReadyEvent event);

    /** Announces a deleted document, so its vectors are removed from the search index. */
    void publishDocumentDeleted(DocumentDeletedEvent event);
}
