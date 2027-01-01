package com.suraj.groundly.documentprocessing.service.cleaner;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.service.reader.ReadDocument;
import com.suraj.groundly.documentprocessing.service.reader.ReadPage;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DefaultTextCleanerTest {

    private final DefaultTextCleaner cleaner = new DefaultTextCleaner();

    @Test
    void normalizesPdfTextNoise() {
        var document =
                new ReadDocument(
                        "  First\t line  \r\n\r\n1\r\n\f Page 2 \n\n\nSecond   line  ",
                        List.of(),
                        Map.of("pageCount", 2));

        var cleaned = cleaner.clean(document);

        assertThat(cleaned.text()).isEqualTo("First line\n\nSecond line");
        assertThat(cleaned.metadata())
                .containsEntry("pageCount", 2)
                .containsEntry("cleanedCharacterCount", 23);
    }

    @Test
    void cleansEachPageAndDropsPagesThatEndUpEmpty() {
        var document =
                new ReadDocument(
                        "ignored when pages are given",
                        List.of(
                                new ReadPage(1, "  First\t page  \r\n", Map.of()),
                                new ReadPage(2, "\n 2 \n", Map.of()),
                                new ReadPage(3, "Third page", Map.of())),
                        Map.of());

        var cleaned = cleaner.clean(document);

        assertThat(cleaned.pages())
                .containsExactly(
                        new CleanedPage(1, "First page"), new CleanedPage(3, "Third page"));
        assertThat(cleaned.text()).isEqualTo("First page\n\nThird page");
    }

    @Test
    void missingPagesAndMissingPageTextAreTreatedAsEmpty() {
        var withoutPages = new ReadDocument("Some text", null, Map.of());
        var blankPage = new ReadDocument("x", List.of(new ReadPage(1, null, Map.of())), Map.of());

        assertThat(cleaner.clean(withoutPages).pages()).isEmpty();
        assertThat(cleaner.clean(withoutPages).text()).isEqualTo("Some text");
        assertThat(cleaner.clean(blankPage).text()).isEqualTo("x");
    }
}
