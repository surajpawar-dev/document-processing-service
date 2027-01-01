package com.suraj.groundly.documentprocessing.service.collection;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.CollectionRequest;
import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.entity.DocumentCollection;
import com.suraj.groundly.documentprocessing.exception.CollectionNameTakenException;
import com.suraj.groundly.documentprocessing.exception.CollectionNotFoundException;
import com.suraj.groundly.documentprocessing.exception.CollectionReadOnlyException;
import com.suraj.groundly.documentprocessing.exception.ValidationException;
import com.suraj.groundly.documentprocessing.mapper.CollectionMapper;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DefaultCollectionService implements CollectionService {

    private static final Logger log = LoggerFactory.getLogger(DefaultCollectionService.class);
    private static final String UNKNOWN_DOCUMENTS = "These documents were not found: ";
    private static final String SIGN_IN_TO_SHARE = "Sign-in must be on to share collections";
    private static final String NOT_WITH_YOURSELF = "You already own this collection";
    private static final String TOO_MANY_MEMBERS =
            "A collection can be shared with at most "
                    + ApplicationConstants.MAX_COLLECTION_MEMBERS
                    + " people";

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
    public PagedResponse<CollectionResponse> listShared(Pageable pageable) {
        return caller.email()
                .map(
                        email ->
                                PagedResponse.from(
                                        collectionRepository
                                                .findSharedWith(email, pageable)
                                                .map(collectionMapper::toSharedResponse)))
                .orElseGet(() -> PagedResponse.from(Page.empty(pageable)));
    }

    @Override
    @Transactional(readOnly = true)
    public CollectionResponse get(UUID collectionId) {
        return collectionRepository
                .findByIdAndOwnerId(collectionId, owner())
                .map(collectionMapper::toResponse)
                .or(() -> sharedWithCaller(collectionId).map(collectionMapper::toSharedResponse))
                .orElseThrow(() -> new CollectionNotFoundException(collectionId));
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
        caller.email().ifPresent(collection::setOwnerEmail);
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
        caller.email().ifPresent(collection::setOwnerEmail);
        log.info("Collection updated collectionId={}", collectionId);
        return collectionMapper.toResponse(collectionRepository.save(collection));
    }

    @Override
    @Transactional
    public void delete(UUID collectionId) {
        collectionRepository.delete(owned(collectionId));
        log.info("Collection deleted collectionId={}", collectionId);
    }

    @Override
    @Transactional
    public CollectionResponse share(UUID collectionId, String email) {
        DocumentCollection collection = owned(collectionId);
        String ownEmail =
                caller.email().orElseThrow(() -> new ValidationException(SIGN_IN_TO_SHARE));
        String member = normalized(email);
        if (member.equals(ownEmail)) {
            throw new ValidationException(NOT_WITH_YOURSELF);
        }
        if (!collection.getSharedWith().contains(member)
                && collection.getSharedWith().size()
                        >= ApplicationConstants.MAX_COLLECTION_MEMBERS) {
            throw new ValidationException(TOO_MANY_MEMBERS);
        }
        collection.setOwnerEmail(ownEmail);
        collection.getSharedWith().add(member);
        log.info(
                "Collection shared collectionId={} members={}",
                collectionId,
                collection.getSharedWith().size());
        return collectionMapper.toResponse(collectionRepository.save(collection));
    }

    @Override
    @Transactional
    public void unshare(UUID collectionId, String email) {
        String member = normalized(email);
        DocumentCollection collection =
                collectionRepository
                        .findByIdAndOwnerId(collectionId, owner())
                        .or(
                                () ->
                                        sharedWithCaller(collectionId)
                                                .filter(
                                                        shared ->
                                                                caller.email()
                                                                        .orElseThrow()
                                                                        .equals(member)))
                        .orElseThrow(() -> leaveOrNotFound(collectionId));
        if (collection.getSharedWith().remove(member)) {
            collectionRepository.save(collection);
            log.info("Collection unshared collectionId={}", collectionId);
        }
    }

    private RuntimeException leaveOrNotFound(UUID collectionId) {
        return sharedWithCaller(collectionId).isPresent()
                ? new CollectionReadOnlyException(collectionId)
                : new CollectionNotFoundException(collectionId);
    }

    private Optional<DocumentCollection> sharedWithCaller(UUID collectionId) {
        return caller.email()
                .flatMap(email -> collectionRepository.findSharedWith(collectionId, email));
    }

    private static String normalized(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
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

    /**
     * One of the caller's own collections. A collection only shared with the caller is read-only,
     * and any other is reported as not found.
     */
    private DocumentCollection owned(UUID collectionId) {
        return collectionRepository
                .findByIdAndOwnerId(collectionId, owner())
                .orElseThrow(
                        () ->
                                sharedWithCaller(collectionId).isPresent()
                                        ? new CollectionReadOnlyException(collectionId)
                                        : new CollectionNotFoundException(collectionId));
    }

    private String owner() {
        return caller.id().orElse(ApplicationConstants.LOCAL_OWNER);
    }
}
