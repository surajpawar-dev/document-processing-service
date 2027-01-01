package com.suraj.groundly.documentprocessing.service.conflict;

import com.suraj.groundly.documentprocessing.util.TextMatch;
import com.suraj.groundly.documentprocessing.util.TextMatch.NumberMention;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Finds sentences in different documents that are about the same point but disagree: they share
 * most of their words, and either give different numbers or one says not where the other does not.
 * Versions of one document are never compared with each other, because a new version is expected to
 * change things.
 */
@Component
public class ConflictFinder {

    /** Share of the shorter sentence's words two sentences need to be on the same point. */
    static final double SAME_POINT = 0.6;

    /** Fewest content words two sentences must share. */
    static final int MIN_SHARED = 3;

    /** The most disagreements one search returns, closest first. */
    static final int MAX_CONFLICTS = 50;

    /** Words found in more sentences than this say little about the point and are not used. */
    private static final int COMMON_WORD = 200;

    private static final String REASON_NUMBERS = "One says %s, the other says %s.";
    static final String REASON_OPPOSITE = "One says it, the other says it is not so.";
    private static final String JOINER = " or ";

    /** A document's text, split into sentences, ready to compare. */
    public record Source(
            UUID documentId,
            UUID versionGroupId,
            String fileName,
            String title,
            Instant uploadedAt,
            int versionNumber,
            List<Passage> passages) {}

    /** A passage of a document. */
    public record Passage(UUID chunkId, Integer chunkOrder, Integer pageNumber, String content) {}

    private record Sentence(int source, Passage passage, String text, Set<String> terms) {}

    /** The disagreements between the sources, closest first, and how many sentences were read. */
    public Found find(List<Source> sources) {
        List<Sentence> sentences = sentences(sources);
        Map<String, List<Integer>> byWord = new HashMap<>();
        for (int i = 0; i < sentences.size(); i++) {
            for (String term : sentences.get(i).terms()) {
                byWord.computeIfAbsent(term, key -> new ArrayList<>()).add(i);
            }
        }
        List<Conflict> conflicts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < sentences.size(); i++) {
            Sentence first = sentences.get(i);
            for (Map.Entry<Integer, Integer> candidate : shared(i, first, byWord).entrySet()) {
                Sentence second = sentences.get(candidate.getKey());
                if (!comparable(sources, first, second)) {
                    continue;
                }
                int smaller = Math.min(first.terms().size(), second.terms().size());
                double closeness = (double) candidate.getValue() / smaller;
                if (candidate.getValue() < MIN_SHARED || closeness < SAME_POINT) {
                    continue;
                }
                Conflict conflict = conflict(sources, first, second, closeness);
                if (conflict != null && seen.add(key(first, second))) {
                    conflicts.add(conflict);
                }
            }
        }
        conflicts.sort(Comparator.comparingDouble(Conflict::closeness).reversed());
        return new Found(
                conflicts.subList(0, Math.min(MAX_CONFLICTS, conflicts.size())), sentences.size());
    }

    /** What {@link #find} found. */
    public record Found(List<Conflict> conflicts, int sentencesChecked) {}

    /** Why two sentences on the same point disagree, or {@code null} when they agree. */
    static String disagreement(String first, String second) {
        Set<String> firstNumbers = values(TextMatch.mentions(first));
        Set<String> secondNumbers = values(TextMatch.mentions(second));
        if (!firstNumbers.isEmpty() && !secondNumbers.isEmpty()) {
            Set<String> onlyFirst = new LinkedHashSet<>(firstNumbers);
            onlyFirst.removeAll(secondNumbers);
            Set<String> onlySecond = new LinkedHashSet<>(secondNumbers);
            onlySecond.removeAll(firstNumbers);
            if (!onlyFirst.isEmpty() && !onlySecond.isEmpty()) {
                return REASON_NUMBERS.formatted(
                        String.join(JOINER, onlyFirst), String.join(JOINER, onlySecond));
            }
        }
        if (TextMatch.negated(first) != TextMatch.negated(second)) {
            return REASON_OPPOSITE;
        }
        return null;
    }

    private static List<Sentence> sentences(List<Source> sources) {
        List<Sentence> sentences = new ArrayList<>();
        for (int s = 0; s < sources.size(); s++) {
            Set<String> seen = new HashSet<>();
            String heading = sources.get(s).title();
            for (Passage passage : sources.get(s).passages()) {
                for (String sentence : TextMatch.sentences(passage.content())) {
                    String text = withoutHeading(sentence, heading);
                    Set<String> terms = TextMatch.terms(text);
                    if (terms.size() >= MIN_SHARED && seen.add(text)) {
                        sentences.add(new Sentence(s, passage, text, terms));
                    }
                }
            }
        }
        return sentences;
    }

    /**
     * Drops the document's title from the start of a sentence. Page readers often join a heading to
     * the first sentence under it, as in "Travel policy Book flights 14 days ahead."
     */
    static String withoutHeading(String sentence, String heading) {
        if (heading == null
                || sentence.length() <= heading.length() + 1
                || !sentence.regionMatches(true, 0, heading, 0, heading.length())
                || !Character.isWhitespace(sentence.charAt(heading.length()))) {
            return sentence;
        }
        String rest = sentence.substring(heading.length()).strip();
        return Character.isUpperCase(rest.charAt(0)) ? rest : sentence;
    }

    /** Later sentences from other sources that share words with this one, and how many. */
    private static Map<Integer, Integer> shared(
            int index, Sentence sentence, Map<String, List<Integer>> byWord) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (String term : sentence.terms()) {
            List<Integer> with = byWord.get(term);
            if (with.size() > COMMON_WORD) {
                continue;
            }
            for (int other : with) {
                if (other > index) {
                    counts.merge(other, 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    private static boolean comparable(List<Source> sources, Sentence first, Sentence second) {
        if (first.source() == second.source()) {
            return false;
        }
        UUID firstGroup = sources.get(first.source()).versionGroupId();
        return firstGroup == null
                || !firstGroup.equals(sources.get(second.source()).versionGroupId());
    }

    private static Conflict conflict(
            List<Source> sources, Sentence first, Sentence second, double closeness) {
        String reason = disagreement(first.text(), second.text());
        if (reason == null) {
            return null;
        }
        boolean firstIsOlder =
                !sources.get(first.source())
                        .uploadedAt()
                        .isAfter(sources.get(second.source()).uploadedAt());
        Sentence older = firstIsOlder ? first : second;
        Sentence newer = firstIsOlder ? second : first;
        String ordered = firstIsOlder ? reason : disagreement(older.text(), newer.text());
        ConflictKind kind =
                REASON_OPPOSITE.equals(ordered) ? ConflictKind.OPPOSITE : ConflictKind.NUMBERS;
        return new Conflict(
                kind,
                ordered,
                side(sources, older, newer),
                side(sources, newer, older),
                Math.round(closeness * 100) / 100.0);
    }

    private static ConflictSide side(List<Source> sources, Sentence sentence, Sentence other) {
        Source source = sources.get(sentence.source());
        Set<String> otherNumbers = values(TextMatch.mentions(other.text()));
        List<String> marks =
                TextMatch.mentions(sentence.text()).stream()
                        .filter(mention -> !otherNumbers.contains(mention.value()))
                        .map(NumberMention::text)
                        .distinct()
                        .toList();
        return new ConflictSide(
                source.documentId(),
                source.fileName(),
                source.title(),
                source.uploadedAt(),
                source.versionNumber(),
                sentence.passage().chunkId(),
                sentence.passage().chunkOrder(),
                sentence.passage().pageNumber(),
                sentence.text(),
                sentence.passage().content(),
                marks);
    }

    private static Set<String> values(List<NumberMention> mentions) {
        Set<String> values = new LinkedHashSet<>();
        mentions.forEach(mention -> values.add(mention.value()));
        return values;
    }

    private static String key(Sentence first, Sentence second) {
        String a = first.text() + '\u0000' + second.text();
        String b = second.text() + '\u0000' + first.text();
        return a.compareTo(b) < 0 ? a : Objects.requireNonNull(b);
    }
}
