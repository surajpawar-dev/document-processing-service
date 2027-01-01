package com.suraj.groundly.documentprocessing.enums;

public enum DocumentProcessingStatus {
    RECEIVED,
    READING,
    CLEANING,
    CHUNKING,
    METADATA_GENERATION,
    STORING,
    READY,
    INDEXED,
    FAILED;

    /** Whether the pipeline is still working on the document. */
    public boolean inProgress() {
        return this != READY && this != INDEXED && this != FAILED;
    }

    /**
     * How far along the document is, from 0 to 100. {@code INDEXED} and {@code FAILED} are both
     * 100, because nothing more will happen to the document.
     */
    public int progressPercent() {
        if (this == FAILED) {
            return 100;
        }
        return Math.round(100f * (ordinal() + 1) / (INDEXED.ordinal() + 1));
    }
}
