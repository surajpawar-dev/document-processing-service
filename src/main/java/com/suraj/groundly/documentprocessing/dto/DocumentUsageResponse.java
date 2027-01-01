package com.suraj.groundly.documentprocessing.dto;

/**
 * How much a person keeps here: their documents and the bytes their files take. The upload service
 * checks this against the storage limit before a new upload.
 */
public record DocumentUsageResponse(long documentCount, long storageBytes) {}
