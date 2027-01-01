package com.suraj.groundly.documentprocessing.dto;

import java.util.List;
import java.util.UUID;

/**
 * The documents the caller may read, their own and those shared with them.
 *
 * @param documentIds the readable documents among those asked about, in the order asked
 */
public record ReadableDocumentsResponse(List<UUID> documentIds) {}
