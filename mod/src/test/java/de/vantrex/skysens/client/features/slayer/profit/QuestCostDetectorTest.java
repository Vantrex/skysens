package de.vantrex.skysens.client.features.slayer.profit;

import org.junit.jupiter.api.Test;

import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lines from the user's own logs (auto-slayer, 2026). */
class QuestCostDetectorTest {

    @Test
    void parsesBankLines() {
        assertEquals(96_000, QuestCostDetector.parseBankLine("Took 96k coins from your bank for auto-slayer...").getAsDouble());
        assertEquals(48_000, QuestCostDetector.parseBankLine("Took 48k coins from your bank for auto-slayer...").getAsDouble());
        assertTrue(QuestCostDetector.parseBankLine("Took 96k coins from your bank for auto-slayer... (2)").isEmpty());
        assertTrue(QuestCostDetector.parseBankLine("Withdrew 96k coins! There's now 1M coins left in the account!").isEmpty());
    }

    @Test
    void bankLineBeforeStartIsTheCost() {
        final QuestCostDetector detector = new QuestCostDetector();
        assertTrue(detector.onBank(96_000, 1_000).isEmpty());
        assertEquals(OptionalDouble.of(96_000), detector.onQuestStart(true, 1_000));
        assertTrue(detector.onPurse(1_000_000, 1_500).isEmpty());
        assertTrue(detector.onPurse(900_000, 2_000).isEmpty(), "already costed");
    }

    @Test
    void bankLineAfterStartIsTheCost() {
        final QuestCostDetector detector = new QuestCostDetector();
        assertTrue(detector.onQuestStart(true, 1_000).isEmpty());
        assertEquals(OptionalDouble.of(48_000), detector.onBank(48_000, 2_000));
    }

    @Test
    void staleBankLineIsNotUsed() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onBank(96_000, 1_000);
        assertTrue(detector.onQuestStart(true, 60_000).isEmpty());
    }

    @Test
    void purseDecreaseAfterStartIsTheCost() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onPurse(1_260_024_568L, 100);
        detector.onQuestStart(true, 1_000);
        assertEquals(OptionalDouble.of(100_000), detector.onPurse(1_259_924_568L, 1_500));
        assertTrue(detector.onPurse(1_259_000_000L, 2_000).isEmpty(), "one cost per quest");
    }

    @Test
    void purseDecreaseJustBeforeStartIsTheCost() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onPurse(500_000, 100);
        detector.onPurse(450_000, 500);
        assertEquals(OptionalDouble.of(50_000), detector.onQuestStart(true, 1_000));
    }

    @Test
    void implausibleOrLateDecreasesAreIgnored() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onPurse(50_000_000, 100);
        detector.onQuestStart(true, 1_000);
        assertTrue(detector.onPurse(40_000_000, 1_200).isEmpty(), "10M is no quest cost");
        assertTrue(detector.onPurse(39_999_500, 1_400).isEmpty(), "500 is below the cheapest quest");
        assertTrue(detector.onPurse(39_900_000, 20_000).isEmpty(), "too late");
    }

    @Test
    void questWithoutSeenStartHasNoCost() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onBank(96_000, 1_000);
        assertTrue(detector.onQuestStart(false, 1_000).isEmpty());
        assertTrue(detector.onPurse(1_000_000, 1_100).isEmpty());
    }

    @Test
    void firstReadingAfterResetIsNoDecrease() {
        final QuestCostDetector detector = new QuestCostDetector();
        detector.onPurse(5_000_000, 100);
        detector.resetPurse();
        detector.onQuestStart(true, 1_000);
        assertTrue(detector.onPurse(100_000, 1_100).isEmpty());
    }
}
