package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.features.slayer.profit.QuestAttribution.Pick;
import de.vantrex.skysens.client.features.slayer.profit.QuestAttribution.Span;
import org.junit.jupiter.api.Test;

import static de.vantrex.skysens.client.features.slayer.profit.QuestAttribution.OPEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestAttributionTest {

    @Test
    void chatDropDuringQuest() {
        assertEquals(Pick.CURRENT, QuestAttribution.pick(new Span(1_000, OPEN), null, 50_000, 0));
    }

    @Test
    void chatDropJustAfterEndBelongsToPrevious() {
        // user's log: "VERY RARE DROP!" comes in the same second as "SLAYER QUEST COMPLETE!" and the next start
        assertEquals(Pick.PREVIOUS, QuestAttribution.pick(null, new Span(1_000, 80_000), 82_000, 0));
        assertEquals(Pick.NONE, QuestAttribution.pick(null, new Span(1_000, 80_000), 84_000, 0));
    }

    @Test
    void chatDropWithoutQuestIsNoSlayerDrop() {
        assertEquals(Pick.NONE, QuestAttribution.pick(null, null, 5_000, 0));
    }

    @Test
    void sackSummaryInsideTheQuest() {
        assertEquals(Pick.CURRENT, QuestAttribution.pick(new Span(1_000, OPEN), new Span(0, 900), 60_000, 30_000));
    }

    @Test
    void sackSummarySpanningTwoQuestsGoesToTheLargerPart() {
        // window 50_000..80_000, previous ended at 55_000 (5s), current covers 25s
        assertEquals(Pick.CURRENT, QuestAttribution.pick(new Span(55_000, OPEN), new Span(0, 55_000), 80_000, 30_000));
        assertEquals(Pick.PREVIOUS, QuestAttribution.pick(new Span(75_000, OPEN), new Span(0, 75_000), 80_000, 30_000));
    }

    @Test
    void sackSummaryMostlyOutsideAnyQuestIsNotSlayer() {
        assertEquals(Pick.NONE, QuestAttribution.pick(null, new Span(0, 70_000), 100_000, 30_000));
        assertEquals(Pick.PREVIOUS, QuestAttribution.pick(null, new Span(0, 90_000), 100_000, 30_000));
    }

    // T040: a Tarantula quest left on the sidebar for 8 days took every Diana drop (Griffin Feathers, Chimera books)

    @Test
    void forgottenQuestDoesNotTakeOtherActivitiesDrops() {
        final Pick pick = QuestAttribution.pick(new Span(1_000, OPEN), null, 8 * 86_400_000L, 0);
        assertEquals(Pick.CURRENT, pick);
        assertFalse(QuestAttribution.claims(pick, "Diana"));
        assertFalse(QuestAttribution.claims(pick, "Hub Island"));
        assertFalse(QuestAttribution.claims(pick, null));
    }

    @Test
    void runningQuestTakesSlayerDrops() {
        assertTrue(QuestAttribution.claims(Pick.CURRENT, "Slayer"));
    }

    @Test
    void justEndedQuestKeepsItsBossDrop() {
        // "SLAYER QUEST COMPLETE!" ends the quest, the drop line comes right after; the activity has moved on already
        assertTrue(QuestAttribution.claims(Pick.PREVIOUS, "Hub Island"));
        assertFalse(QuestAttribution.claims(Pick.NONE, "Slayer"));
    }

}
