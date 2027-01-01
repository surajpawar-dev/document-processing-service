package com.suraj.groundly.documentprocessing.service.conflict;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One document's side of a disagreement.
 *
 * @param title the title given at upload, when there is one
 * @param sentence the sentence that disagrees with the other side
 * @param passage the whole passage the sentence is in
 * @param marks the words of the sentence that differ from the other side, such as {@code three}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ConflictSide(
        UUID documentId,
        String fileName,
        String title,
        Instant uploadedAt,
        int versionNumber,
        UUID chunkId,
        Integer chunkOrder,
        Integer pageNumber,
        String sentence,
        String passage,
        List<String> marks) {}
