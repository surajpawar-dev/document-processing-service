package com.suraj.groundly.documentprocessing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A collection to create, or the new values of one being changed.
 *
 * @param name shown in the UI, unique for each owner
 * @param description optional
 * @param documentIds the documents in it; each must be one the caller can see
 */
public record CollectionRequest(
        @NotBlank @Size(max = CollectionRequest.MAX_NAME_LENGTH) String name,
        @Size(max = CollectionRequest.MAX_DESCRIPTION_LENGTH) String description,
        @Size(max = CollectionRequest.MAX_DOCUMENTS) List<@NotNull UUID> documentIds) {

    public static final int MAX_NAME_LENGTH = 120;
    public static final int MAX_DESCRIPTION_LENGTH = 1000;
    public static final int MAX_DOCUMENTS = 500;

    /** The documents, never null. */
    public List<UUID> documentIdsOrEmpty() {
        return documentIds == null ? List.of() : documentIds;
    }
}
