package com.suraj.rag.documentprocessing.enums;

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
}
