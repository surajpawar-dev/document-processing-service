package com.suraj.groundly.documentprocessing.dto;

/**
 * The outcome of deleting a person's data.
 *
 * @param stillProcessing documents that were being processed and were left; try again shortly
 * @param done whether nothing of theirs is left here
 */
public record MyDataDeletion(int stillProcessing, boolean done) {}
