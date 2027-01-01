package com.suraj.groundly.documentprocessing.service.change;

import com.suraj.groundly.documentprocessing.util.TextMatch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Compares two versions of a document sentence by sentence. A sentence found word for word in both
 * is unchanged. A sentence that shares most of its words with one in the other version is the same
 * sentence changed, such as "three days" becoming "five days". The rest were added or removed.
 */
@Component
public class VersionChangeFinder {

    /** Share of the shorter sentence's words two sentences need to be one sentence changed. */
    static final double SAME_SENTENCE = 0.6;

    /** Fewest words two sentences must share to be one sentence changed. */
    static final int MIN_SHARED = 2;

    /** The most changes one comparison returns. */
    static final int MAX_CHANGES = 300;

    static final String REASON_NUMBERS = "Was %s, now %s.";
    static final String REASON_NOW_NOT = "Now says it is not so.";
    static final String REASON_NO_LONGER_NOT = "No longer says it is not so.";
    static final String REASON_REWORDED = "Reworded.";
    private static final String JOINER = " or ";
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern END_MARKS = Pattern.compile("[.!?।:;,]+$");

    /** A passage of one version. */
    public record Passage(UUID chunkId, Integer chunkOrder, Integer pageNumber, String content) {}

    /** What {@link #compare} found. */
    public record Found(List<SentenceChange> changes, int unchanged, boolean limited) {}

    private record Sentence(
            int order, Passage passage, String text, String key, Set<String> terms) {}

    private record Pair(Sentence before, Sentence after, double closeness) {}

    /**
     * The sentences that differ between the earlier and later passages, changed ones first in the
     * later version's order, then added ones, then removed ones in the earlier version's order.
     */
    public Found compare(
            List<Passage> earlier, String earlierTitle, List<Passage> later, String laterTitle) {
        List<Sentence> before = sentences(earlier, earlierTitle);
        List<Sentence> after = sentences(later, laterTitle);
        Set<String> afterKeys = new HashSet<>();
        after.forEach(sentence -> afterKeys.add(sentence.key()));
        Set<String> beforeKeys = new HashSet<>();
        before.forEach(sentence -> beforeKeys.add(sentence.key()));
        List<Sentence> gone = before.stream().filter(s -> !afterKeys.contains(s.key())).toList();
        List<Sentence> fresh = after.stream().filter(s -> !beforeKeys.contains(s.key())).toList();
        int unchanged = after.size() - fresh.size();

        Map<Sentence, Sentence> pairs = pair(gone, fresh);
        Set<Sentence> paired = new HashSet<>(pairs.values());
        List<SentenceChange> changed = new ArrayList<>();
        List<SentenceChange> added = new ArrayList<>();
        for (Sentence sentence : fresh) {
            Sentence old = pairs.get(sentence);
            if (old == null) {
                added.add(new SentenceChange(ChangeKind.ADDED, null, null, side(sentence, null)));
            } else {
                changed.add(
                        new SentenceChange(
                                ChangeKind.CHANGED,
                                reason(old.text(), sentence.text()),
                                side(old, sentence),
                                side(sentence, old)));
            }
        }
        List<SentenceChange> removed =
                gone.stream()
                        .filter(sentence -> !paired.contains(sentence))
                        .map(s -> new SentenceChange(ChangeKind.REMOVED, null, side(s, null), null))
                        .toList();
        List<SentenceChange> all = new ArrayList<>(changed);
        all.addAll(added);
        all.addAll(removed);
        boolean limited = all.size() > MAX_CHANGES;
        return new Found(limited ? all.subList(0, MAX_CHANGES) : all, unchanged, limited);
    }

    /** Why a changed sentence reads differently, in one plain line. */
    static String reason(String before, String after) {
        Set<String> was = values(TextMatch.mentions(before));
        Set<String> now = values(TextMatch.mentions(after));
        Set<String> onlyWas = new LinkedHashSet<>(was);
        onlyWas.removeAll(now);
        Set<String> onlyNow = new LinkedHashSet<>(now);
        onlyNow.removeAll(was);
        if (!onlyWas.isEmpty() && !onlyNow.isEmpty()) {
            return REASON_NUMBERS.formatted(
                    String.join(JOINER, onlyWas), String.join(JOINER, onlyNow));
        }
        boolean wasNot = TextMatch.negated(before);
        boolean nowNot = TextMatch.negated(after);
        if (wasNot != nowNot) {
            return nowNot ? REASON_NOW_NOT : REASON_NO_LONGER_NOT;
        }
        return REASON_REWORDED;
    }

    /** Pairs each new sentence with the removed sentence it most likely replaced, if any. */
    private static Map<Sentence, Sentence> pair(List<Sentence> gone, List<Sentence> fresh) {
        Map<String, List<Sentence>> byWord = new HashMap<>();
        for (Sentence sentence : gone) {
            for (String term : sentence.terms()) {
                byWord.computeIfAbsent(term, key -> new ArrayList<>()).add(sentence);
            }
        }
        List<Pair> candidates = new ArrayList<>();
        for (Sentence sentence : fresh) {
            Map<Sentence, Integer> shared = new HashMap<>();
            for (String term : sentence.terms()) {
                for (Sentence old : byWord.getOrDefault(term, List.of())) {
                    shared.merge(old, 1, Integer::sum);
                }
            }
            shared.forEach(
                    (old, count) -> {
                        int smaller = Math.min(old.terms().size(), sentence.terms().size());
                        double closeness = (double) count / smaller;
                        if (count >= MIN_SHARED && closeness >= SAME_SENTENCE) {
                            candidates.add(new Pair(old, sentence, closeness));
                        }
                    });
        }
        candidates.sort(
                Comparator.comparingDouble(Pair::closeness)
                        .reversed()
                        .thenComparingInt(
                                pair -> Math.abs(pair.before().order() - pair.after().order())));
        Map<Sentence, Sentence> pairs = new HashMap<>();
        Set<Sentence> used = new HashSet<>();
        for (Pair candidate : candidates) {
            if (!pairs.containsKey(candidate.after()) && used.add(candidate.before())) {
                pairs.put(candidate.after(), candidate.before());
            }
        }
        return pairs;
    }

    private static List<Sentence> sentences(List<Passage> passages, String title) {
        List<Sentence> sentences = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Passage passage : passages) {
            for (String raw : TextMatch.sentences(passage.content())) {
                String text = TextMatch.withoutHeading(raw, title);
                Set<String> terms = TextMatch.terms(text);
                String key = key(text);
                if (TextMatch.words(text).size() >= MIN_SHARED && seen.add(key)) {
                    sentences.add(new Sentence(sentences.size(), passage, text, key, terms));
                }
            }
        }
        return sentences;
    }

    private static String key(String text) {
        String flat = SPACES.matcher(text.strip().toLowerCase(Locale.ROOT)).replaceAll(" ");
        return END_MARKS.matcher(flat).replaceAll("");
    }

    private static ChangeSide side(Sentence sentence, Sentence other) {
        return new ChangeSide(
                sentence.text(),
                other == null ? List.of() : TextMatch.differing(sentence.text(), other.text()),
                sentence.passage().chunkId(),
                sentence.passage().chunkOrder(),
                sentence.passage().pageNumber(),
                sentence.passage().content());
    }

    private static Set<String> values(List<TextMatch.NumberMention> mentions) {
        Set<String> values = new LinkedHashSet<>();
        mentions.forEach(mention -> values.add(mention.value()));
        return values;
    }
}
