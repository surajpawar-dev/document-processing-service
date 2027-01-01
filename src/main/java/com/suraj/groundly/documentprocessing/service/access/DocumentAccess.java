package com.suraj.groundly.documentprocessing.service.access;

import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may read a document: its owner, other services and admins, and teammates it reaches through a
 * collection shared with them. Only the owner may change it.
 */
@Component
@RequiredArgsConstructor
public class DocumentAccess {

    private final Caller caller;
    private final CollectionRepository collectionRepository;
    private final DocumentRepository documentRepository;

    /** Whether the caller may read this document. */
    @Transactional(readOnly = true)
    public boolean canRead(Document document) {
        if (caller.canSee(document.getOwnerId())) {
            return true;
        }
        return !shared(List.of(document.getId())).isEmpty();
    }

    /** The documents among these that the caller may read, in the order given. */
    @Transactional(readOnly = true)
    public List<UUID> readable(Collection<UUID> documentIds) {
        Set<UUID> wanted = new LinkedHashSet<>(documentIds);
        if (wanted.isEmpty()) {
            return List.of();
        }
        Set<UUID> allowed = new LinkedHashSet<>();
        documentRepository.findAllById(wanted).stream()
                .filter(document -> caller.canSee(document.getOwnerId()))
                .map(Document::getId)
                .forEach(allowed::add);
        List<UUID> rest = wanted.stream().filter(id -> !allowed.contains(id)).toList();
        allowed.addAll(shared(rest));
        List<UUID> result = new ArrayList<>();
        wanted.stream().filter(allowed::contains).forEach(result::add);
        return result;
    }

    private List<UUID> shared(Collection<UUID> documentIds) {
        if (documentIds.isEmpty()) {
            return List.of();
        }
        return caller.email()
                .map(email -> collectionRepository.sharedDocumentIds(email, documentIds))
                .orElse(List.of());
    }
}
