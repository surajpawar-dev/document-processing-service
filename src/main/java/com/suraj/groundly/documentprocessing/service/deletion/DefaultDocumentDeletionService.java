package com.suraj.groundly.documentprocessing.service.deletion;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.exception.DocumentBusyException;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import java.time.Clock;
import java.util.List;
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
        // Deleting a document deletes every version of it, so no hidden older version is left.
        List<Document> versions =
                document.getVersionGroupId() == null
                        ? List.of(document)
                        : documentRepository.findByVersionGroupIdOrderByVersionNumberDesc(
                                document.getVersionGroupId());
        versions.stream()
                .filter(version -> version.getProcessingStatus().inProgress())
                .findFirst()
                .ifPresent(
                        busy -> {
                            throw new DocumentBusyException(busy.getId());
                        });
        versions.forEach(this::remove);
    }

    @Override
    @Transactional
    public int deleteAllOwnedBy(String ownerId) {
        List<Document> owned = documentRepository.findAllByOwnerIdOrderByCreatedAtAsc(ownerId);
        int busy = 0;
        for (Document document : owned) {
            if (document.getProcessingStatus().inProgress()) {
                busy++;
            } else {
                remove(document);
            }
        }
        log.info(
                "Deleted the documents of owner={} deleted={} stillProcessing={}",
                ownerId,
                owned.size() - busy,
                busy);
        return busy;
    }

    private void remove(Document document) {
        UUID documentId = document.getId();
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
