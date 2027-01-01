package com.suraj.groundly.documentprocessing.service.chunker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.documentprocessing.enums.ChunkingStrategyType;
import com.suraj.groundly.documentprocessing.exception.ChunkingException;
import com.suraj.groundly.documentprocessing.properties.ChunkingProperties;
import com.suraj.groundly.documentprocessing.service.cleaner.CleanedDocument;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ChunkingStrategiesTest {

    private static final int MAX = 120;
    private static final int OVERLAP = 30;

    private static final String TEXT =
            IntStream.range(0, 30)
                    .mapToObj(
                            i ->
                                    "Sentence number "
                                            + i
                                            + " talks about leave policy, carry over; and notice.")
                    .collect(Collectors.joining(" "))
                    .replace("Sentence number 10", "\n\nSentence number 10")
                    .replace("Sentence number 20", "\nSentence number 20");

    private static ChunkingProperties properties(int max, int overlap, int min) {
        ChunkingProperties properties = new ChunkingProperties();
        properties.setMaxChunkSize(max);
        properties.setOverlapSize(overlap);
        properties.setMinChunkSize(min);
        return properties;
    }

    private static ChunkingStrategy strategy(ChunkingStrategyType type, ChunkingProperties p) {
        return switch (type) {
            case FIXED -> new FixedChunkingStrategy(p);
            case SENTENCE -> new SentenceChunkingStrategy(p);
            case RECURSIVE -> new RecursiveChunkingStrategy(p);
        };
    }

    private static List<TextChunk> chunk(ChunkingStrategyType type, String text) {
        return strategy(type, properties(MAX, OVERLAP, 40))
                .chunk(new CleanedDocument(text, Map.of()));
    }

    private static Set<String> words(String text) {
        return Arrays.stream(text.split("\\W+"))
                .filter(word -> !word.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void chunksStayWithinTheMaximumSizeAndAreNumberedInOrder(ChunkingStrategyType type) {
        List<TextChunk> chunks = chunk(type, TEXT);

        assertThat(chunks).hasSizeGreaterThan(5);
        for (int i = 0; i < chunks.size(); i++) {
            TextChunk chunk = chunks.get(i);
            assertThat(chunk.chunkOrder()).isEqualTo(i);
            assertThat(chunk.content().length()).isLessThanOrEqualTo(MAX);
            assertThat(chunk.metadata())
                    .containsEntry("strategy", type.name())
                    .containsEntry("length", chunk.content().length());
            assertThat((int) chunk.metadata().get("charEnd"))
                    .isGreaterThanOrEqualTo((int) chunk.metadata().get("charStart"));
        }
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void noWordIsLost(ChunkingStrategyType type) {
        String joined =
                chunk(type, TEXT).stream().map(TextChunk::content).collect(Collectors.joining(" "));

        assertThat(words(joined)).containsAll(words(TEXT));
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void neighbouringChunksOverlap(ChunkingStrategyType type) {
        List<TextChunk> chunks = chunk(type, TEXT);

        long overlapping =
                IntStream.range(1, chunks.size())
                        .filter(
                                i -> {
                                    Set<String> previous = words(chunks.get(i - 1).content());
                                    return words(chunks.get(i).content()).stream()
                                            .anyMatch(previous::contains);
                                })
                        .count();
        assertThat(overlapping).isPositive();
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void emptyOrMissingTextGivesNoChunks(ChunkingStrategyType type) {
        assertThat(chunk(type, "   \r\n\t ")).isEmpty();
        assertThat(chunk(type, null)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void aShortTextIsOneChunk(ChunkingStrategyType type) {
        List<TextChunk> chunks = chunk(type, "  A short\r\nnote.  ");

        assertThat(chunks)
                .singleElement()
                .extracting(TextChunk::content)
                .isEqualTo("A short note.");
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void aWordLongerThanTheLimitIsCutIntoWindows(ChunkingStrategyType type) {
        String longWord = "x".repeat(MAX * 3);

        List<TextChunk> chunks = chunk(type, "Start. " + longWord + " end.");

        assertThat(chunks)
                .allSatisfy(c -> assertThat(c.content().length()).isLessThanOrEqualTo(MAX));
        assertThat(chunks.stream().mapToInt(c -> c.content().length()).sum())
                .isGreaterThanOrEqualTo(longWord.length());
    }

    @Test
    void sentencesAreKeptWholeWhenTheyFit() {
        List<TextChunk> chunks = chunk(ChunkingStrategyType.SENTENCE, TEXT);

        assertThat(chunks).isNotEmpty().allSatisfy(c -> assertThat(c.content()).endsWith("."));
    }

    @Test
    void withoutOverlapTheFixedWindowsDoNotRepeatText() {
        List<TextChunk> chunks =
                strategy(ChunkingStrategyType.FIXED, properties(50, 0, 10))
                        .chunk(new CleanedDocument(TEXT, Map.of()));

        int total = chunks.stream().mapToInt(c -> c.content().length()).sum();
        assertThat(total).isLessThanOrEqualTo(ChunkingSupport.normalizeText(TEXT).length());
    }

    @Test
    void theResolverFindsEachStrategyAndRefusesAMissingOne() {
        ChunkingProperties p = properties(MAX, OVERLAP, 40);
        ChunkingStrategyResolver resolver =
                new ChunkingStrategyResolver(List.of(new FixedChunkingStrategy(p)));

        assertThat(resolver.resolve(ChunkingStrategyType.FIXED))
                .isInstanceOf(FixedChunkingStrategy.class);
        assertThatThrownBy(() -> resolver.resolve(ChunkingStrategyType.SENTENCE))
                .isInstanceOf(ChunkingException.class);
    }

    @ParameterizedTest
    @EnumSource(ChunkingStrategyType.class)
    void aFailureInsideAStrategyIsAChunkingError(ChunkingStrategyType type) {
        ChunkingProperties broken =
                new ChunkingProperties() {
                    @Override
                    public int getMaxChunkSize() {
                        throw new IllegalStateException("bad settings");
                    }
                };
        ChunkingStrategy strategy = strategy(type, broken);
        CleanedDocument document = new CleanedDocument(TEXT, Map.of());

        assertThatThrownBy(() -> strategy.chunk(document)).isInstanceOf(ChunkingException.class);
    }
}
