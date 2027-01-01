package com.suraj.groundly.documentprocessing.service.cleaner;

import com.suraj.groundly.documentprocessing.exception.CleaningException;
import com.suraj.groundly.documentprocessing.service.reader.ReadDocument;
import com.suraj.groundly.documentprocessing.service.reader.ReadPage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class DefaultTextCleaner implements TextCleaner {

    private static final Pattern WINDOWS_LINE_ENDING = Pattern.compile("\\r\\n?");
    private static final Pattern FORM_FEED = Pattern.compile("\\f");
    private static final Pattern HORIZONTAL_WHITESPACE = Pattern.compile("[\\t\\x0B ]+");
    private static final Pattern LEADING_SPACES = Pattern.compile("(?m)^ ++");
    private static final Pattern TRAILING_SPACES = Pattern.compile("(?m) ++$");
    private static final Pattern EXCESSIVE_BLANK_LINES = Pattern.compile("\\n{3,}");
    private static final Pattern STANDALONE_PAGE_NUMBER =
            Pattern.compile("(?m)^\\s*(?:page\\s*)?\\d+\\s*$", Pattern.CASE_INSENSITIVE);

    private static final String PAGE_SEPARATOR = "\n\n";

    @Override
    public CleanedDocument clean(ReadDocument document) {
        try {
            var rawText = document.text() == null ? "" : document.text();
            var pages = cleanPages(document.pages());
            var cleaned =
                    pages.isEmpty()
                            ? normalize(rawText)
                            : String.join(
                                    PAGE_SEPARATOR, pages.stream().map(CleanedPage::text).toList());

            var metadata = new LinkedHashMap<>(document.metadata());
            metadata.put("originalCharacterCount", rawText.length());
            metadata.put("cleanedCharacterCount", cleaned.length());

            return new CleanedDocument(cleaned, metadata, pages);
        } catch (RuntimeException ex) {
            throw new CleaningException("Unable to clean extracted text", ex);
        }
    }

    private static List<CleanedPage> cleanPages(List<ReadPage> pages) {
        if (pages == null) {
            return List.of();
        }
        return pages.stream()
                .map(
                        page ->
                                new CleanedPage(
                                        page.pageNumber(),
                                        normalize(Objects.toString(page.text(), ""))))
                .filter(page -> !page.text().isEmpty())
                .toList();
    }

    private static String normalize(String text) {
        var normalized = WINDOWS_LINE_ENDING.matcher(text).replaceAll("\n");
        normalized = FORM_FEED.matcher(normalized).replaceAll(PAGE_SEPARATOR);
        normalized = HORIZONTAL_WHITESPACE.matcher(normalized).replaceAll(" ");
        normalized = STANDALONE_PAGE_NUMBER.matcher(normalized).replaceAll("");
        normalized = LEADING_SPACES.matcher(normalized).replaceAll("");
        normalized = TRAILING_SPACES.matcher(normalized).replaceAll("");
        return EXCESSIVE_BLANK_LINES.matcher(normalized).replaceAll(PAGE_SEPARATOR).trim();
    }
}
