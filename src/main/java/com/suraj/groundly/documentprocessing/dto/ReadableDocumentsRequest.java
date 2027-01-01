package com.suraj.groundly.documentprocessing.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Documents to check before searching them.
 *
 * @param documentIds the documents asked about
 */
public record ReadableDocumentsRequest(
        @NotNull @Size(max = CollectionRequest.MAX_DOCUMENTS) List<@NotNull UUID> documentIds) {}
