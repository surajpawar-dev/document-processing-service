package com.suraj.groundly.documentprocessing.service.conflict;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentChunk;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.ChunkRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares the caller's documents with each other and reports where they disagree. With no
 * documents named it compares the caller's newest ones, one version of each.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConflictService {

    /** The most documents one search compares. */
    public static final int MAX_DOCUMENTS = 50;

    /** The most passages read from each document. */
    static final int MAX_PASSAGES = 400;

    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final DocumentAccess documentAccess;
    private final Caller caller;
    private final ConflictFinder finder;

    @Transactional(readOnly = true)
    public ConflictReport find(ConflictRequest request) {
        Picked picked = documents(request);
        boolean limited = picked.limited();
        List<ConflictFinder.Source> sources = new ArrayList<>();
        for (Document document : picked.documents()) {
            List<DocumentChunk> chunks =
                    chunkRepository.findByDocumentIdOrderByChunkOrderAsc(
                            document.getId(), PageRequest.of(0, MAX_PASSAGES + 1));
            if (chunks.size() > MAX_PASSAGES) {
                limited = true;
                chunks = chunks.subList(0, MAX_PASSAGES);
            }
            sources.add(source(document, chunks));
        }
        ConflictFinder.Found found = finder.find(sources);
        log.info(
                "Compared {} documents ({} sentences): {} disagreements",
                sources.size(),
                found.sentencesChecked(),
                found.conflicts().size());
        return new ConflictReport(
                found.conflicts(), sources.size(), found.sentencesChecked(), limited);
    }

    private Picked documents(ConflictRequest request) {
        if (request.documentIds().isEmpty()) {
            PageRequest newest =
                    PageRequest.of(
                            0,
                            MAX_DOCUMENTS + 1,
                            Sort.by(Sort.Direction.DESC, ApplicationConstants.CREATED_AT_FIELD));
            List<Document> latest =
                    caller
                            .ownerScope()
                            .map(owner -> documentRepository.findLatestByOwnerId(owner, newest))
                            .orElseGet(() -> documentRepository.findLatest(newest))
                            .getContent()
                            .stream()
                            .filter(ConflictService::searchable)
                            .toList();
            boolean limited = latest.size() > MAX_DOCUMENTS;
            return new Picked(limited ? latest.subList(0, MAX_DOCUMENTS) : latest, limited);
        }
        List<Document> chosen =
                documentRepository
                        .findAllById(documentAccess.readable(request.documentIds()))
                        .stream()
                        .filter(ConflictService::searchable)
                        .sorted(Comparator.comparing(Document::getCreatedAt))
                        .toList();
        return new Picked(chosen, false);
    }

    private static boolean searchable(Document document) {
        return document.getProcessingStatus() == DocumentProcessingStatus.INDEXED
                || document.getProcessingStatus() == DocumentProcessingStatus.READY;
    }

    private static ConflictFinder.Source source(Document document, List<DocumentChunk> chunks) {
        Map<String, Object> metadata = document.getMetadata();
        Object title = metadata == null ? null : metadata.get(ApplicationConstants.METADATA_TITLE);
        return new ConflictFinder.Source(
                document.getId(),
                document.getVersionGroupId(),
                document.getFileName(),
                title instanceof String text && !text.isBlank() ? text : null,
                document.getCreatedAt(),
                document.getVersionNumber(),
                chunks.stream()
                        .map(
                                chunk ->
                                        new ConflictFinder.Passage(
                                                chunk.getId(),
                                                chunk.getChunkOrder(),
                                                chunk.getPageNumber(),
                                                chunk.getContent()))
                        .toList());
    }

    private record Picked(List<Document> documents, boolean limited) {}
}
