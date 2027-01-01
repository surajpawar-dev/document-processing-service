package com.suraj.groundly.documentprocessing.service.conflict;

import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Which documents to compare.
 *
 * @param documentIds compares these; the caller's newest documents when empty
 */
public record ConflictRequest(@Size(max = ConflictService.MAX_DOCUMENTS) List<UUID> documentIds) {

    public ConflictRequest {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }
}
