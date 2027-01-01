package com.suraj.groundly.documentprocessing.dto;

import java.util.UUID;

/** The fields of the embedding service's embedding-created message that this service uses. */
public record EmbeddingCreatedEvent(UUID documentId, String status, String errorMessage) {}
