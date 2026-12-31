package com.suraj.rag.documentprocessing.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CollectionResponse(
        UUID id,
        String name,
        String description,
        List<UUID> documentIds,
        Instant createdAt,
        Instant updatedAt) {}
