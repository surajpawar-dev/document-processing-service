package com.suraj.groundly.documentprocessing.service.version;

import com.suraj.groundly.documentprocessing.dto.DocumentDeletedEvent;
import com.suraj.groundly.documentprocessing.dto.DocumentVersionResponse;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.event.DocumentEventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Versions of one document. A new upload can be made the newest version of a document; the older
 * versions keep answering questions until it is indexed, then leave the search index and the
 * document list. Their rows and files stay, so the history can be read and each file opened.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentVersionService {

    static final String NOT_NEWEST = "Only the newest version of a document can be replaced";
    static final String SAME_DOCUMENT = "A document cannot be a new version of itself";
    static final String ALREADY_VERSIONED = "That upload is already a version of another document";
    static final String SUPERSEDED = "An earlier version cannot be processed again";

    private final DocumentRepository documentRepository;
    private final DocumentEventPublisher eventPublisher;
    private final DocumentAccess documentAccess;
    private final Caller caller;
    private final Clock clock;

    /**
     * Every version of the document, newest first. Someone it is shared with sees only the version
     * they can read.
     */
    @Transactional(readOnly = true)
    public List<DocumentVersionResponse> versions(UUID documentId) {
        Document document =
                documentRepository
                        .findById(documentId)
                        .filter(documentAccess::canRead)
                        .orElseThrow(() -> new DocumentNotFoundException(documentId));
        List<Document> versions =
                document.getVersionGroupId() == null || !caller.canSee(document.getOwnerId())
                        ? List.of(document)
                        : documentRepository.findByVersionGroupIdOrderByVersionNumberDesc(
                                document.getVersionGroupId());
        UUID current = current(versions);
        return versions.stream().map(version -> toResponse(version, current)).toList();
    }

    /**
     * Makes {@code uploadedId} the newest version of {@code documentId}. Both must be the caller's.
     * If the upload is already indexed, it replaces the older versions at once.
     */
    @Transactional
    public List<DocumentVersionResponse> addVersion(UUID documentId, UUID uploadedId) {
        if (documentId.equals(uploadedId)) {
            throw new ValidationException(SAME_DOCUMENT);
        }
        Document existing = managed(documentId);
        Document uploaded = managed(uploadedId);
        UUID group =
                existing.getVersionGroupId() == null
                        ? existing.getId()
                        : existing.getVersionGroupId();
        if (group.equals(uploaded.getVersionGroupId())) {
            return versions(documentId);
        }
        if (uploaded.getVersionGroupId() != null) {
            throw new ValidationException(ALREADY_VERSIONED);
        }
        List<Document> siblings =
                existing.getVersionGroupId() == null
                        ? List.of(existing)
                        : documentRepository.findByVersionGroupIdOrderByVersionNumberDesc(group);
        int newest = siblings.stream().mapToInt(Document::getVersionNumber).max().orElse(1);
        if (existing.getVersionNumber() != newest) {
            throw new ValidationException(NOT_NEWEST);
        }
        documentRepository.setVersion(existing.getId(), group, existing.getVersionNumber());
        documentRepository.setVersion(uploaded.getId(), group, newest + 1);
        existing.setVersionGroupId(group);
        uploaded.setVersionGroupId(group);
        uploaded.setVersionNumber(newest + 1);
        log.info(
                "Document version added documentId={} version={} group={}",
                uploaded.getId(),
                uploaded.getVersionNumber(),
                group);
        if (uploaded.getProcessingStatus() == DocumentProcessingStatus.INDEXED) {
            supersedeOlder(uploaded.getId());
        }
        return versions(uploaded.getId());
    }

    /**
     * Called once a document is indexed: older versions of it stop answering questions. Their
     * collection links move to the new version and their vectors are removed from the index.
     */
    @Transactional
    public void supersedeOlder(UUID documentId) {
        Document document = documentRepository.findById(documentId).orElse(null);
        if (document == null || document.getVersionGroupId() == null) {
            return;
        }
        documentRepository
                .findByVersionGroupIdOrderByVersionNumberDesc(document.getVersionGroupId())
                .stream()
                .filter(older -> older.getVersionNumber() < document.getVersionNumber())
                .filter(older -> older.getSupersededAt() == null)
                .forEach(older -> supersede(older, document));
    }

    /** Whether the document has been replaced by a newer version. */
    public static boolean isSuperseded(Document document) {
        return document.getSupersededAt() != null;
    }

    /** Stops a superseded version from being processed again, which would bring it back. */
    public static void requireNotSuperseded(Document document) {
        if (isSuperseded(document)) {
            throw new ValidationException(SUPERSEDED);
        }
    }

    private void supersede(Document older, Document newer) {
        Instant now = clock.instant();
        if (documentRepository.markSuperseded(older.getId(), now) == 0) {
            return;
        }
        older.setSupersededAt(now);
        documentRepository.copyCollectionLinks(older.getId(), newer.getId());
        documentRepository.removeCollectionLinks(older.getId());
        eventPublisher.publishDocumentDeleted(
                new DocumentDeletedEvent(older.getId(), older.getOwnerId(), clock.instant()));
        log.info("Document version superseded documentId={} by={}", older.getId(), newer.getId());
    }

    private Document managed(UUID documentId) {
        return documentRepository
                .findById(documentId)
                .filter(document -> caller.canManage(document.getOwnerId()))
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    /**
     * The version answering questions now: the newest indexed one still in use, else the newest.
     */
    private static UUID current(List<Document> versions) {
        return versions.stream()
                .filter(version -> version.getSupersededAt() == null)
                .filter(
                        version ->
                                version.getProcessingStatus() == DocumentProcessingStatus.INDEXED)
                .max(Comparator.comparingInt(Document::getVersionNumber))
                .or(
                        () ->
                                versions.stream()
                                        .filter(version -> version.getSupersededAt() == null)
                                        .min(Comparator.comparingInt(Document::getVersionNumber)))
                .map(Document::getId)
                .orElse(null);
    }

    private static DocumentVersionResponse toResponse(Document version, UUID current) {
        return new DocumentVersionResponse(
                version.getId(),
                version.getVersionNumber(),
                version.getFileName(),
                version.getProcessingStatus(),
                version.getId().equals(current),
                version.getPageCount(),
                version.getSizeBytes(),
                version.getCreatedAt(),
                version.getSupersededAt());
    }
}
