package com.suraj.groundly.documentprocessing.service.change;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One sentence that differs between two versions.
 *
 * @param reason one plain line, such as "Was 3, now 5."; empty for added and removed sentences
 * @param before the sentence in the earlier version; empty when it was added
 * @param after the sentence in this version; empty when it was removed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SentenceChange(ChangeKind kind, String reason, ChangeSide before, ChangeSide after) {}
