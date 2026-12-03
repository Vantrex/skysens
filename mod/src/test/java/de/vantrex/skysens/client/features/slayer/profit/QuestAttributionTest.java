package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.features.slayer.profit.QuestAttribution.Pick;
import de.vantrex.skysens.client.features.slayer.rng.SlayerTypeEnum;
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

    /** claims() for a drop that is neither a Diana nor a slayer item. */
    private static boolean claimsGeneric(Pick pick, String activity, boolean progressing, boolean bossUp) {
        return QuestAttribution.claims(pick, activity, progressing, bossUp, false, false);
    }

    @Test
    void forgottenQuestDoesNotTakeOtherActivitiesDrops() {
        final Pick pick = QuestAttribution.pick(new Span(1_000, OPEN), null, 8 * 86_400_000L, 0);
        assertEquals(Pick.CURRENT, pick);
        // the quest isn't progressing, so the activity is Diana or the island
        assertFalse(QuestAttribution.claims(pick, "Diana", false, false, true, false));
        assertFalse(claimsGeneric(pick, "Diana", false, false));
        assertFalse(claimsGeneric(pick, "Hub Island", false, false));
        assertFalse(claimsGeneric(pick, null, false, false));
        // even its own slayer loot type isn't taken while the quest is stalled and the player digs
        assertFalse(QuestAttribution.claims(pick, "Diana", false, false, false, true));
    }

    @Test
    void runningQuestTakesSlayerDrops() {
        assertTrue(claimsGeneric(Pick.CURRENT, "Slayer", true, false));
        assertTrue(claimsGeneric(Pick.CURRENT, "Slayer", true, true));
    }

    @Test
    void justEndedQuestKeepsItsBossDrop() {
        // "SLAYER QUEST COMPLETE!" ends the quest, the drop line comes right after; the activity has moved on already
        assertTrue(claimsGeneric(Pick.PREVIOUS, "Hub Island", false, false));
        assertTrue(QuestAttribution.claims(Pick.PREVIOUS, "Diana", false, false, false, true));
        assertFalse(claimsGeneric(Pick.NONE, "Slayer", true, true));
    }

    // Diana and a Revenant quest at the same time: Graveyard zombies on the Hub progress the quest while digging

    @Test
    void overlapDianaItemsStayDiana() {
        assertFalse(QuestAttribution.claims(Pick.CURRENT, "Diana", true, false, true, false));
        assertFalse(QuestAttribution.claims(Pick.CURRENT, "Diana", true, true, true, false));
        assertFalse(QuestAttribution.claims(Pick.PREVIOUS, "Diana", true, false, true, false));
    }

    @Test
    void overlapBossLootAndSlayerItemsGoToSlayer() {
        assertTrue(claimsGeneric(Pick.CURRENT, "Diana", true, true)); // boss up
        assertTrue(QuestAttribution.claims(Pick.CURRENT, "Diana", true, false, false, true)); // Revenant Flesh, Foul Flesh
    }

    @Test
    void overlapGenericMobDropsStayDiana() {
        // Rotten Flesh, Bone from Graveyard zombies
        assertFalse(claimsGeneric(Pick.CURRENT, "Diana", true, false));
    }

    @Test
    void slayerItemsOfTheQuestType() {
        assertTrue(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "REVENANT_FLESH", "Revenant Flesh"));
        assertTrue(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "FOUL_FLESH", "Foul Flesh"));
        assertTrue(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "ENCHANTMENT_SMITE_6", "Enchanted Book (Smite VI)"));
        assertFalse(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "ROTTEN_FLESH", "Rotten Flesh"));
        assertFalse(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "TARANTULA_WEB", "Tarantula Web"));
        assertFalse(SlayerQuestItems.isSlayerItem(SlayerTypeEnum.REVENANT, "GRIFFIN_FEATHER", "Griffin Feather"));
        // unknown quest type: any slayer's
        assertTrue(SlayerQuestItems.isSlayerItem(null, "WOLF_TOOTH", "Wolf Tooth"));
        assertFalse(SlayerQuestItems.isSlayerItem(null, "BONE", "Bone"));
    }

}
