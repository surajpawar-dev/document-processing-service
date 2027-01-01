package com.suraj.groundly.documentprocessing.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Makes an uploaded document the newest version of another.
 *
 * @param documentId the newly uploaded document
 */
public record AddVersionRequest(@NotNull UUID documentId) {}
