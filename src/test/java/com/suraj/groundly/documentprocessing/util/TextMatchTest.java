package com.suraj.groundly.documentprocessing.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.util.TextMatch.NumberMention;
import org.junit.jupiter.api.Test;

class TextMatchTest {

    @Test
    void mentionsKeepTheWordsAsWrittenAndTheirValues() {
        assertThat(TextMatch.mentions("Up to three days, or 3.0 hours, for 1,200 rupees."))
                .containsExactlyInAnyOrder(
                        new NumberMention("three", "3"),
                        new NumberMention("3.0", "3"),
                        new NumberMention("1,200", "1200"));
    }

    @Test
    void yearsAreNotCountedAsAmounts() {
        assertThat(TextMatch.mentions("The 2026 policy allows 14 days."))
                .extracting(NumberMention::value)
                .containsExactly("14");
    }

    @Test
    void sentencesDropListMarkersAndSplitLines() {
        assertThat(TextMatch.sentences("- Claims close after 30 days.\n2. Receipts are kept."))
                .containsExactly("Claims close after 30 days.", "Receipts are kept.");
    }

    @Test
    void differingMarksTheWordsTheOtherSentenceLacks() {
        assertThat(
                        TextMatch.differing(
                                "Staff may work three days, not on Fridays.",
                                "Staff may work five days on Fridays."))
                .containsExactly("three", "not");
        assertThat(
                        TextMatch.differing(
                                "Travel policy 2027 applies.", "Travel policy 2026 applies."))
                .isEmpty();
    }
}
