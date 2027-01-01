package com.suraj.groundly.documentprocessing.service.cleaner;

import java.util.List;
import java.util.Map;

/**
 * Cleaned text of a document.
 *
 * @param pages the cleaned text of each page, in order, when the source has pages. The document
 *     text is these pages joined by a blank line. Empty for files without pages.
 */
public record CleanedDocument(String text, Map<String, Object> metadata, List<CleanedPage> pages) {

    public CleanedDocument {
        pages = pages == null ? List.of() : List.copyOf(pages);
    }

    public CleanedDocument(String text, Map<String, Object> metadata) {
        this(text, metadata, List.of());
    }
}
