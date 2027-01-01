package com.suraj.groundly.documentprocessing.service.change;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What differs between a version of a document and the version before it.
 *
 * @param previousDocumentId the earlier version; empty for a first version
 * @param ready whether both versions have been read, so the comparison is complete
 * @param summary one plain line, such as "2 sentences changed, 1 added and 1 removed."
 * @param limited whether some passages or changes were left out to keep the answer quick
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VersionChanges(
        UUID documentId,
        String fileName,
        int versionNumber,
        Instant uploadedAt,
        UUID previousDocumentId,
        Integer previousVersionNumber,
        Instant previousUploadedAt,
        boolean ready,
        String summary,
        int changed,
        int added,
        int removed,
        int unchanged,
        List<SentenceChange> changes,
        boolean limited) {}
