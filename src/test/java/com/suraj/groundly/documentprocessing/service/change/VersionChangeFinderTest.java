package com.suraj.groundly.documentprocessing.service.change;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.service.change.VersionChangeFinder.Found;
import com.suraj.groundly.documentprocessing.service.change.VersionChangeFinder.Passage;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VersionChangeFinderTest {

    private final VersionChangeFinder finder = new VersionChangeFinder();

    private static List<Passage> passages(String... texts) {
        int[] order = {0};
        return Arrays.stream(texts)
                .map(text -> new Passage(UUID.randomUUID(), order[0]++, null, text))
                .toList();
    }

    @Test
    void aChangedNumberAnAddedAndARemovedSentenceAreEachFound() {
        Found found =
                finder.compare(
                        passages(
                                "Employees may work remotely up to three days a week.",
                                "Remote work needs a manager's approval. The gym opens at six."),
                        "Remote work guide",
                        passages(
                                "Employees may work remotely up to five days a week.",
                                "Remote work needs a manager's approval.",
                                "Home internet is paid up to 1,000 rupees a month."),
                        "Remote work guide");

        assertThat(found.unchanged()).isEqualTo(1);
        assertThat(found.changes())
                .extracting(SentenceChange::kind)
                .containsExactly(ChangeKind.CHANGED, ChangeKind.ADDED, ChangeKind.REMOVED);
        SentenceChange changed = found.changes().get(0);
        assertThat(changed.reason()).isEqualTo("Was 3, now 5.");
        assertThat(changed.before().marks()).containsExactly("three");
        assertThat(changed.after().marks()).containsExactly("five");
        assertThat(found.changes().get(1).after().sentence())
                .isEqualTo("Home internet is paid up to 1,000 rupees a month.");
        assertThat(found.changes().get(1).before()).isNull();
        assertThat(found.changes().get(2).before().sentence()).isEqualTo("The gym opens at six.");
        assertThat(found.changes().get(2).after()).isNull();
    }

    @Test
    void sayingNotIsNamedAsTheChange() {
        Found found =
                finder.compare(
                        passages("Taxi fares are reimbursed after ten at night."),
                        null,
                        passages("Taxi fares are not reimbursed after ten at night."),
                        null);

        SentenceChange change = found.changes().get(0);
        assertThat(change.reason()).isEqualTo(VersionChangeFinder.REASON_NOW_NOT);
        assertThat(change.after().marks()).containsExactly("not");
        assertThat(VersionChangeFinder.reason("Fares are not paid.", "Fares are paid."))
                .isEqualTo(VersionChangeFinder.REASON_NO_LONGER_NOT);
    }

    @Test
    void aRewordedSentenceMarksTheNewWords() {
        Found found =
                finder.compare(
                        passages("Receipts must be kept for every claim over 500 rupees."),
                        null,
                        passages("Receipts must be uploaded for every claim over 500 rupees."),
                        null);

        SentenceChange change = found.changes().get(0);
        assertThat(change.reason()).isEqualTo(VersionChangeFinder.REASON_REWORDED);
        assertThat(change.before().marks()).containsExactly("kept");
        assertThat(change.after().marks()).containsExactly("uploaded");
    }

    @Test
    void theSameTextWithDifferentSpacingOrAHeadingIsUnchanged() {
        Found found =
                finder.compare(
                        passages(
                                "Travel policy Book flights 14 days ahead.",
                                "Hotels cost  up to 180 USD."),
                        "Travel policy",
                        passages("Book flights 14 days ahead", "Hotels cost up to 180 USD."),
                        null);

        assertThat(found.changes()).isEmpty();
        assertThat(found.unchanged()).isEqualTo(2);
    }

    @Test
    void unrelatedSentencesAreAddedAndRemovedNotPaired() {
        Found found =
                finder.compare(
                        passages("The office opens at eight in the morning."),
                        null,
                        passages("Parking passes are renewed every January."),
                        null);

        assertThat(found.changes())
                .extracting(SentenceChange::kind)
                .containsExactly(ChangeKind.ADDED, ChangeKind.REMOVED);
    }
}
