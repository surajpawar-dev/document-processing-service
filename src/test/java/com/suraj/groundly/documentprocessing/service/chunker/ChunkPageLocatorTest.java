package com.suraj.groundly.documentprocessing.service.chunker;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedPage;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ChunkPageLocatorTest {

    private final ChunkPageLocator locator = new ChunkPageLocator();

    @Test
    void eachChunkGetsThePageItStartsOn() {
        var document =
                document(
                        new CleanedPage(1, "Alpha beta\ngamma."),
                        new CleanedPage(3, "Delta epsilon."),
                        new CleanedPage(4, "Zeta eta theta."));
        var chunks =
                List.of(
                        chunk(0, "Alpha beta gamma."),
                        chunk(1, "gamma. Delta"),
                        chunk(2, "epsilon. Zeta eta"),
                        chunk(3, "theta."));

        assertThat(locator.withPages(document, chunks))
                .extracting(TextChunk::pageNumber)
                .containsExactly(1, 1, 3, 4);
    }

    @Test
    void overlappingChunksAreFoundInOrderAndAMissingChunkKeepsNoPage() {
        var document = document(new CleanedPage(1, "same words"), new CleanedPage(2, "same words"));
        var chunks = List.of(chunk(0, "same words"), chunk(1, "same words"), chunk(2, "elsewhere"));

        var located = locator.withPages(document, chunks);

        assertThat(located).extracting(TextChunk::pageNumber).containsExactly(1, 2, null);
        assertThat(located.get(0).metadata()).containsEntry("strategy", "FIXED");
    }

    @Test
    void documentsWithoutPagesAreLeftAlone() {
        var chunks = List.of(chunk(0, "text"));

        assertThat(locator.withPages(new CleanedDocument("text", Map.of()), chunks))
                .isSameAs(chunks);
        assertThat(locator.withPages(document(new CleanedPage(1, "text")), List.of())).isEmpty();
    }

    private static CleanedDocument document(CleanedPage... pages) {
        return new CleanedDocument("unused", Map.of(), List.of(pages));
    }

    private static TextChunk chunk(int order, String content) {
        return new TextChunk(
                order, content, null, null, null, null, null, null, Map.of("strategy", "FIXED"));
    }
}
