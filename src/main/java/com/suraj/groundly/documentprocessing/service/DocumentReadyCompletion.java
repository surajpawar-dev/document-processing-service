package com.suraj.groundly.documentprocessing.service;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.DocumentReadyEvent;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Marks a document READY and announces it in one transaction. */
@Component
public class DocumentReadyCompletion {

    private final DocumentStorageService storageService;
    private final DocumentEventPublisher eventPublisher;
    private final Clock clock;

    public DocumentReadyCompletion(
            DocumentStorageService storageService,
            DocumentEventPublisher eventPublisher,
            Clock clock) {
        this.storageService = storageService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public Document markReady(UUID documentId) {
        Document ready =
                storageService.updateStatus(
                        documentId,
                        DocumentProcessingStatus.READY,
                        ApplicationConstants.STATUS_READY);
        eventPublisher.publishDocumentReady(
                new DocumentReadyEvent(
                        ready.getId(),
                        ready.getChecksum(),
                        ready.getChunkCount(),
                        clock.instant()));
        return ready;
    }
}
