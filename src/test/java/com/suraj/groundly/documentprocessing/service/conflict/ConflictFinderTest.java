package com.suraj.groundly.documentprocessing.service.conflict;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.service.conflict.ConflictFinder.Passage;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictFinder.Source;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConflictFinderTest {

    private static final Instant JANUARY = Instant.parse("2026-01-10T10:00:00Z");
    private static final Instant JUNE = Instant.parse("2026-06-10T10:00:00Z");

    private final ConflictFinder finder = new ConflictFinder();

    private static Source source(String name, Instant uploaded, UUID group, String... passages) {
        return new Source(
                UUID.randomUUID(),
                group,
                name,
                null,
                uploaded,
                1,
                java.util.Arrays.stream(passages)
                        .map(text -> new Passage(UUID.randomUUID(), 0, 2, text))
                        .toList());
    }

    @Test
    void differentNumbersOnTheSamePointAreFoundWithTheOlderDocumentFirst() {
        Source newer =
                source(
                        "remote-2026.html",
                        JUNE,
                        null,
                        "Employees may work remotely up to three days a week.");
        Source older =
                source(
                        "handbook.pdf",
                        JANUARY,
                        null,
                        "Staff may work remotely two days a week. The office opens at eight.");

        List<Conflict> conflicts = finder.find(List.of(newer, older)).conflicts();

        assertThat(conflicts).hasSize(1);
        Conflict conflict = conflicts.get(0);
        assertThat(conflict.kind()).isEqualTo(ConflictKind.NUMBERS);
        assertThat(conflict.reason()).isEqualTo("One says 2, the other says 3.");
        assertThat(conflict.older().fileName()).isEqualTo("handbook.pdf");
        assertThat(conflict.older().sentence())
                .isEqualTo("Staff may work remotely two days a week.");
        assertThat(conflict.older().marks()).containsExactly("two");
        assertThat(conflict.newer().marks()).containsExactly("three");
        assertThat(conflict.newer().pageNumber()).isEqualTo(2);
    }

    @Test
    void oneSayingNotIsAnOppositeConflict() {
        Source first =
                source("a.html", JANUARY, null, "Taxi fares are reimbursed for late travel.");
        Source second =
                source("b.html", JUNE, null, "Taxi fares are not reimbursed for late travel.");

        Conflict conflict = finder.find(List.of(first, second)).conflicts().get(0);

        assertThat(conflict.kind()).isEqualTo(ConflictKind.OPPOSITE);
        assertThat(conflict.reason()).isEqualTo(ConflictFinder.REASON_OPPOSITE);
    }

    @Test
    void documentsThatAgreeOrTalkAboutOtherThingsHaveNoConflicts() {
        Source first = source("a.html", JANUARY, null, "Flights are booked 14 days ahead.");
        Source second =
                source(
                        "b.html",
                        JUNE,
                        null,
                        "Flights are booked 14 days ahead. Hotels cost up to 180 USD a night.");

        assertThat(finder.find(List.of(first, second)).conflicts()).isEmpty();
    }

    @Test
    void versionsOfOneDocumentAreNotComparedWithEachOther() {
        UUID group = UUID.randomUUID();
        Source first = source("policy.pdf", JANUARY, group, "Claims close after 30 days.");
        Source second = source("policy.pdf", JUNE, group, "Claims close after 45 days.");

        assertThat(finder.find(List.of(first, second)).conflicts()).isEmpty();
    }

    @Test
    void sentencesInTheSameDocumentAreNotCompared() {
        Source only =
                source(
                        "a.html",
                        JANUARY,
                        null,
                        "Claims close after 30 days. Claims close after 45 days.");

        assertThat(finder.find(List.of(only)).conflicts()).isEmpty();
    }

    @Test
    void aYearInAHeadingIsNotADisagreement() {
        assertThat(
                        ConflictFinder.disagreement(
                                "Travel policy 2026 Book flights 14 days ahead.",
                                "Travel policy 2027 Book flights 14 days ahead."))
                .isNull();
    }

    @Test
    void aRepeatedPassageIsReportedOnce() {
        Source first =
                source(
                        "a.html",
                        JANUARY,
                        null,
                        "Claims close after 30 days.",
                        "Claims close after 30 days.");
        Source second = source("b.html", JUNE, null, "Claims close after 45 days.");

        ConflictFinder.Found found = finder.find(List.of(first, second));

        assertThat(found.conflicts()).hasSize(1);
        assertThat(found.sentencesChecked()).isEqualTo(2);
    }

    @Test
    void aHeadingJoinedToTheFirstSentenceIsDropped() {
        assertThat(
                        com.suraj.groundly.documentprocessing.util.TextMatch.withoutHeading(
                                "Remote work policy 2026 Employees may work remotely.",
                                "Remote work policy 2026"))
                .isEqualTo("Employees may work remotely.");
        assertThat(
                        com.suraj.groundly.documentprocessing.util.TextMatch.withoutHeading(
                                "Travel policy rules apply.", "Travel policy"))
                .isEqualTo("Travel policy rules apply.");
        assertThat(
                        com.suraj.groundly.documentprocessing.util.TextMatch.withoutHeading(
                                "Flights are booked early.", null))
                .isEqualTo("Flights are booked early.");
    }
}
