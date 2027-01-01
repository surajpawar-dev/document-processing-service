package com.suraj.groundly.documentprocessing.service.cleaner;

/** The cleaned text of one page of the source document. Page numbers start at 1. */
public record CleanedPage(int pageNumber, String text) {}
