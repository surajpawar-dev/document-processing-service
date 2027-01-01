package com.suraj.groundly.documentprocessing.service.conflict;

/** How two passages on the same point disagree. */
public enum ConflictKind {
    /** They give different numbers, such as 3 days and 5 days. */
    NUMBERS,
    /** One says something and the other says it is not so. */
    OPPOSITE
}
