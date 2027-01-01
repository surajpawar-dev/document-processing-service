package com.suraj.groundly.documentprocessing.dto;

import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import java.time.Instant;
import java.util.UUID;

public record DocumentStatusResponse(
        UUID documentId,
        DocumentProcessingStatus status,
        String failureReason,
        Instant updatedAt) {}
