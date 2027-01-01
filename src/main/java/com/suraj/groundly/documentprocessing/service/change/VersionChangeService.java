package com.suraj.groundly.documentprocessing.service.change;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Says what differs between a version of a document and the version uploaded before it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class VersionChangeService {

    /** The most passages read from each version. */
    static final int MAX_PASSAGES = 400;

    static final String FIRST_VERSION = "This is the first version.";
    static final String NOT_READY =
            "Version %d is still being read, so the comparison is not ready.";
    static final String NO_CHANGES = "The text did not change.";
    private static final String CHANGED = "changed";
    private static final String ADDED = "added";
    private static final String REMOVED = "removed";
    private static final String SENTENCE = "sentence";
    private static final String SENTENCES = "sentences";
    private static final String AND = " and ";
    private static final String COMMA = ", ";
    private static final String END = ".";

    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final DocumentAccess documentAccess;
    private final Caller caller;
    private final VersionChangeFinder finder;

    @Transactional(readOnly = true)
    public VersionChanges changes(UUID documentId) {
        Document document =
                documentRepository
                        .findById(documentId)
                        .filter(documentAccess::canRead)
                        .orElseThrow(() -> new DocumentNotFoundException(documentId));
        Optional<Document> previous = previous(document);
        if (previous.isEmpty()) {
            return empty(document, null, true, FIRST_VERSION);
        }
        Document earlier = previous.get();
        if (!read(document) || !read(earlier)) {
            Document waiting = read(document) ? earlier : document;
            return empty(document, earlier, false, NOT_READY.formatted(waiting.getVersionNumber()));
        }
        boolean[] limited = {false};
        VersionChangeFinder.Found found =
                finder.compare(
                        passages(earlier, limited), title(earlier),
                        passages(document, limited), title(document));
        int changed = count(found, ChangeKind.CHANGED);
        int added = count(found, ChangeKind.ADDED);
        int removed = count(found, ChangeKind.REMOVED);
        log.info(
                "Compared versions documentId={} previous={} changed={} added={} removed={}",
                document.getId(),
                earlier.getId(),
                changed,
                added,
                removed);
        return new VersionChanges(
                document.getId(),
                document.getFileName(),
                document.getVersionNumber(),
                document.getCreatedAt(),
                earlier.getId(),
                earlier.getVersionNumber(),
                earlier.getCreatedAt(),
                true,
                summary(changed, added, removed),
                changed,
                added,
                removed,
                found.unchanged(),
                found.changes(),
                limited[0] || found.limited());
    }

    /** "2 sentences changed, 1 added and 1 removed." */
    static String summary(int changed, int added, int removed) {
        List<String> parts = new ArrayList<>();
        addPart(parts, changed, CHANGED);
        addPart(parts, added, ADDED);
        addPart(parts, removed, REMOVED);
        if (parts.isEmpty()) {
            return NO_CHANGES;
        }
        if (parts.size() == 1) {
            return parts.get(0) + END;
        }
        String last = parts.remove(parts.size() - 1);
        return String.join(COMMA, parts) + AND + last + END;
    }

    /** The first part names the sentences ("2 sentences added"), later ones only count them. */
    private static void addPart(List<String> parts, int count, String what) {
        if (count == 0) {
            return;
        }
        String noun = parts.isEmpty() ? " " + (count == 1 ? SENTENCE : SENTENCES) : "";
        parts.add(count + noun + " " + what);
    }

    /** The version uploaded just before this one, when the caller may see it. */
    private Optional<Document> previous(Document document) {
        if (document.getVersionGroupId() == null || !caller.canSee(document.getOwnerId())) {
            return Optional.empty();
        }
        return documentRepository
                .findByVersionGroupIdOrderByVersionNumberDesc(document.getVersionGroupId())
                .stream()
                .filter(version -> version.getVersionNumber() < document.getVersionNumber())
                .max(Comparator.comparingInt(Document::getVersionNumber));
    }

    private static boolean read(Document document) {
        return document.getProcessingStatus() == DocumentProcessingStatus.INDEXED
                || document.getProcessingStatus() == DocumentProcessingStatus.READY;
    }

    private List<VersionChangeFinder.Passage> passages(Document document, boolean[] limited) {
        List<DocumentChunk> chunks =
                chunkRepository.findByDocumentIdOrderByChunkOrderAsc(
                        document.getId(), PageRequest.of(0, MAX_PASSAGES + 1));
        if (chunks.size() > MAX_PASSAGES) {
            limited[0] = true;
            chunks = chunks.subList(0, MAX_PASSAGES);
        }
        return chunks.stream()
                .map(
                        chunk ->
                                new VersionChangeFinder.Passage(
                                        chunk.getId(),
                                        chunk.getChunkOrder(),
                                        chunk.getPageNumber(),
                                        chunk.getContent()))
                .toList();
    }

    private static String title(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        Object title = metadata == null ? null : metadata.get(ApplicationConstants.METADATA_TITLE);
        return title instanceof String text && !text.isBlank() ? text : null;
    }

    private static int count(VersionChangeFinder.Found found, ChangeKind kind) {
        return (int) found.changes().stream().filter(change -> change.kind() == kind).count();
    }

    private static VersionChanges empty(
            Document document, Document earlier, boolean ready, String summary) {
        return new VersionChanges(
                document.getId(),
                document.getFileName(),
                document.getVersionNumber(),
                document.getCreatedAt(),
                earlier == null ? null : earlier.getId(),
                earlier == null ? null : earlier.getVersionNumber(),
                earlier == null ? null : earlier.getCreatedAt(),
                ready,
                summary,
                0,
                0,
                0,
                0,
                List.of(),
                false);
    }
}
