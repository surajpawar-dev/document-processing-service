package com.suraj.rag.documentprocessing.service.deletion;

import com.suraj.rag.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.rag.documentprocessing.entity.Document;
import com.suraj.rag.documentprocessing.exception.DocumentBusyException;
import com.suraj.rag.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.rag.documentprocessing.platform.security.Caller;
import com.suraj.rag.documentprocessing.repository.DocumentRepository;
import com.suraj.rag.documentprocessing.service.event.DocumentEventPublisher;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DefaultDocumentDeletionService implements DocumentDeletionService {

    private static final Logger log = LoggerFactory.getLogger(DefaultDocumentDeletionService.class);

    private final DocumentRepository documentRepository;
    private final DocumentEventPublisher eventPublisher;
    private final ApplicationEventPublisher applicationEvents;
    private final Caller caller;
    private final Clock clock;

    @Override
    @Transactional
    public void delete(UUID documentId) {
        Document document =
                documentRepository
                        .findById(documentId)
                        .filter(found -> caller.canManage(found.getOwnerId()))
                        .orElseThrow(() -> new DocumentNotFoundException(documentId));
        if (document.getProcessingStatus().inProgress()) {
            throw new DocumentBusyException(documentId);
        }
        // Chunks, history and collection links go with it through the database's cascades.
        documentRepository.deleteDocument(documentId);
        eventPublisher.publishDocumentDeleted(
                new DocumentDeletedEvent(documentId, document.getOwnerId(), clock.instant()));
        applicationEvents.publishEvent(
                new StoredFileRemoval(
                        documentId, document.getSourceBucket(), document.getSourceKey()));
        log.info("Document deleted documentId={}", documentId);
    }
}
