package com.suraj.groundly.documentprocessing.service.change;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * A sentence as one version has it.
 *
 * @param marks the words of the sentence that the other version does not have, for highlighting
 * @param passage the whole passage the sentence is in
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChangeSide(
        String sentence,
        List<String> marks,
        UUID chunkId,
        Integer chunkOrder,
        Integer pageNumber,
        String passage) {}
