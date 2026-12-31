package com.suraj.rag.documentprocessing.service.collection;

import com.suraj.rag.documentprocessing.constants.ApplicationConstants;
import com.suraj.rag.documentprocessing.dto.CollectionRequest;
import com.suraj.rag.documentprocessing.dto.CollectionResponse;
import com.suraj.rag.documentprocessing.dto.PagedResponse;
import com.suraj.rag.documentprocessing.entity.Document;
import com.suraj.rag.documentprocessing.entity.DocumentCollection;
import com.suraj.rag.documentprocessing.exception.CollectionNameTakenException;
import com.suraj.rag.documentprocessing.exception.CollectionNotFoundException;
import com.suraj.rag.documentprocessing.exception.ValidationException;
import com.suraj.rag.documentprocessing.mapper.CollectionMapper;
import com.suraj.rag.documentprocessing.platform.security.Caller;
import com.suraj.rag.documentprocessing.repository.CollectionRepository;
import com.suraj.rag.documentprocessing.repository.DocumentRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DefaultCollectionService implements CollectionService {

    private static final Logger log = LoggerFactory.getLogger(DefaultCollectionService.class);
    private static final String UNKNOWN_DOCUMENTS = "These documents were not found: ";

    private final CollectionRepository collectionRepository;
    private final DocumentRepository documentRepository;
    private final CollectionMapper collectionMapper;
    private final Caller caller;

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<CollectionResponse> list(Pageable pageable) {
        return PagedResponse.from(
                collectionRepository
                        .findByOwnerId(owner(), pageable)
                        .map(collectionMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public CollectionResponse get(UUID collectionId) {
        return collectionMapper.toResponse(owned(collectionId));
    }

    @Override
    @Transactional
    public CollectionResponse create(CollectionRequest request) {
        String owner = owner();
        String name = request.name().strip();
        if (collectionRepository.existsByOwnerIdAndNameIgnoreCase(owner, name)) {
            throw new CollectionNameTakenException(name);
        }
        DocumentCollection collection = new DocumentCollection();
        collection.setOwnerId(owner);
        apply(collection, name, request);
        DocumentCollection saved = collectionRepository.save(collection);
        log.info("Collection created collectionId={}", saved.getId());
        return collectionMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public CollectionResponse update(UUID collectionId, CollectionRequest request) {
        DocumentCollection collection = owned(collectionId);
        String name = request.name().strip();
        if (collectionRepository.existsByOwnerIdAndNameIgnoreCaseAndIdNot(
                collection.getOwnerId(), name, collectionId)) {
            throw new CollectionNameTakenException(name);
        }
        apply(collection, name, request);
        log.info("Collection updated collectionId={}", collectionId);
        return collectionMapper.toResponse(collectionRepository.save(collection));
    }

    @Override
    @Transactional
    public void delete(UUID collectionId) {
        collectionRepository.delete(owned(collectionId));
        log.info("Collection deleted collectionId={}", collectionId);
    }

    private void apply(DocumentCollection collection, String name, CollectionRequest request) {
        collection.setName(name);
        collection.setDescription(request.description());
        Set<UUID> documentIds = new LinkedHashSet<>(request.documentIdsOrEmpty());
        requireVisible(documentIds);
        collection.getDocumentIds().clear();
        collection.getDocumentIds().addAll(documentIds);
    }

    /** Every document must exist and be one the caller may see; unknown ids are named. */
    private void requireVisible(Set<UUID> documentIds) {
        if (documentIds.isEmpty()) {
            return;
        }
        Set<UUID> visible =
                documentRepository.findAllById(documentIds).stream()
                        .filter(document -> caller.canSee(document.getOwnerId()))
                        .map(Document::getId)
                        .collect(Collectors.toSet());
        List<UUID> unknown = documentIds.stream().filter(id -> !visible.contains(id)).toList();
        if (!unknown.isEmpty()) {
            throw new ValidationException(UNKNOWN_DOCUMENTS + unknown);
        }
    }

    private DocumentCollection owned(UUID collectionId) {
        return collectionRepository
                .findByIdAndOwnerId(collectionId, owner())
                .orElseThrow(() -> new CollectionNotFoundException(collectionId));
    }

    private String owner() {
        return caller.id().orElse(ApplicationConstants.LOCAL_OWNER);
    }
}
