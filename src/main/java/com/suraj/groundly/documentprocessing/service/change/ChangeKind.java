package com.suraj.groundly.documentprocessing.service.change;

/** What happened to a sentence between two versions of a document. */
public enum ChangeKind {
    /** The sentence is still there but says something different. */
    CHANGED,
    /** The sentence is new in this version. */
    ADDED,
    /** The sentence was in the earlier version and is gone. */
    REMOVED
}
