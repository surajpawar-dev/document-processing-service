package com.suraj.groundly.documentprocessing.service.chunker;

import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedPage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Sets the page each chunk starts on, for documents that have pages.
 *
 * <p>Chunks have their whitespace collapsed, so the search runs over the document text with its
 * whitespace collapsed the same way. Chunks come in order and may overlap, so each search starts
 * just after where the previous chunk started. A chunk that cannot be found keeps no page.
 */
@Component
public class ChunkPageLocator {

    private static final Pattern ANY_WHITESPACE = Pattern.compile("\\s++");
    private static final String SPACE = " ";

    public List<TextChunk> withPages(CleanedDocument document, List<TextChunk> chunks) {
        if (document.pages().isEmpty() || chunks.isEmpty()) {
            return chunks;
        }
        var pageText = new StringBuilder();
        var pageStarts = new int[document.pages().size()];
        var pageNumbers = new int[document.pages().size()];
        int index = 0;
        for (CleanedPage page : document.pages()) {
            if (!pageText.isEmpty()) {
                pageText.append(SPACE);
            }
            pageStarts[index] = pageText.length();
            pageNumbers[index] = page.pageNumber();
            pageText.append(collapse(page.text()));
            index++;
        }

        var text = pageText.toString();
        var located = new ArrayList<TextChunk>(chunks.size());
        int searchFrom = 0;
        for (TextChunk chunk : chunks) {
            int start = text.indexOf(collapse(chunk.content()), searchFrom);
            if (start < 0) {
                located.add(chunk);
                continue;
            }
            located.add(withPage(chunk, pageNumbers[pageIndex(pageStarts, start)]));
            searchFrom = start + 1;
        }
        return List.copyOf(located);
    }

    private static int pageIndex(int[] pageStarts, int offset) {
        int found = Arrays.binarySearch(pageStarts, offset);
        return found >= 0 ? found : -found - 2;
    }

    private static String collapse(String text) {
        return text == null ? "" : ANY_WHITESPACE.matcher(text).replaceAll(SPACE).trim();
    }

    private static TextChunk withPage(TextChunk chunk, int pageNumber) {
        return new TextChunk(
                chunk.chunkOrder(),
                chunk.content(),
                pageNumber,
                chunk.section(),
                chunk.title(),
                chunk.language(),
                chunk.source(),
                chunk.parentChunkId(),
                chunk.metadata());
    }
}
