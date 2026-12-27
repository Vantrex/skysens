package de.vantrex.skysens.client.features.chatfilter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropSummaryTest {

    private final DropSummary<String> summary = new DropSummary<>();

    @Test
    void dueOneIntervalAfterTheFirstDrop() {
        assertFalse(this.summary.isDue(1_000_000, 60_000));
        this.summary.add("A", "A", 1, 10, 5_000);
        this.summary.add("A", "A", 1, 10, 50_000);

        assertFalse(this.summary.isDue(64_999, 60_000));
        assertTrue(this.summary.isDue(65_000, 60_000));
    }

    @Test
    void drainsAddedUpMostValuableFirstAndStartsOver() {
        this.summary.add("A", "A", 1, 10, 0);
        this.summary.add("B", "B", 2, 30, 1);
        this.summary.add("A", "A", 3, 15, 2);

        assertEquals(List.of(new DropTally<>("B", 2, 30), new DropTally<>("A", 4, 25)), this.summary.drain());
        assertTrue(this.summary.isEmpty());

        this.summary.add("A", "A", 1, 10, 100_000);
        assertFalse(this.summary.isDue(100_001, 60_000));
    }

}
