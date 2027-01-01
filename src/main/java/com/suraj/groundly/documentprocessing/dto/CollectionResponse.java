package com.suraj.groundly.documentprocessing.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A collection as the caller sees it.
 *
 * @param readOnly true when a teammate shared it with the caller, who can search it but not change
 *     it
 * @param ownerEmail who shared it, shown on collections shared with the caller
 * @param sharedWith the teammates it is shared with; only its owner sees this list
 */
public record CollectionResponse(
        UUID id,
        String name,
        String description,
        List<UUID> documentIds,
        Instant createdAt,
        Instant updatedAt,
        boolean readOnly,
        String ownerEmail,
        List<String> sharedWith) {}
