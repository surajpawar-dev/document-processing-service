package com.suraj.groundly.documentprocessing.service.conflict;

/**
 * Two documents that say different things about the same point.
 *
 * @param reason one plain line, such as "One says 3, the other says 5."
 * @param older the side from the document uploaded first
 * @param newer the side from the document uploaded later
 * @param closeness how much of the shorter sentence the two share, from 0 to 1
 */
public record Conflict(
        ConflictKind kind,
        String reason,
        ConflictSide older,
        ConflictSide newer,
        double closeness) {}
