package com.suraj.groundly.documentprocessing.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Sent when a document is deleted, so the embedding service removes its vectors.
 *
 * @param documentId the deleted document
 * @param ownerId who owned it, or null for documents stored before owners were kept
 * @param deletedAt when it was deleted
 */
public record DocumentDeletedEvent(UUID documentId, String ownerId, Instant deletedAt) {}
