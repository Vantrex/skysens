package de.vantrex.skysens.client.skyblock.diana;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DianaTrackerTest {

    // lines copied from the user's logs (2026-12-01/02), formatting stripped

    @Test
    void cocoonOfDianaMobs() {
        final var cocoon = DianaLineParser.parseCocoon("CAUGHT! You cocooned a Empyrean Cretan Bull!").orElseThrow();
        assertEquals(MythologicalMob.CRETAN_BULL, cocoon.mob());
        assertEquals("Empyrean", cocoon.tier());
        assertEquals(MythologicalMob.STRANDED_NYMPH,
                DianaLineParser.parseCocoon("CAUGHT! You cocooned a Empyrean Stranded Nymph!").orElseThrow().mob());
        assertEquals(MythologicalMob.MINOS_HUNTER,
                DianaLineParser.parseCocoon("CAUGHT! You cocooned a Empyrean Minos Hunter!").orElseThrow().mob());
        assertEquals(MythologicalMob.SIAMESE_LYNXES,
                DianaLineParser.parseCocoon("CAUGHT! You cocooned a Exalted Siamese Lynxes!").orElseThrow().mob());
    }

    @Test
    void huntingCocoonsAreNotDiana() {
        assertTrue(DianaLineParser.parseCocoon("CAUGHT! You cocooned a Kindleheart Demon!").isEmpty());
        assertTrue(DianaLineParser.parseCocoon("CAUGHT! You cocooned a Wolf!").isEmpty());
        assertTrue(DianaLineParser.parseCocoon("CAUGHT! You cocooned a Voidling Fanatic!").isEmpty());
        assertTrue(DianaLineParser.parseCocoon("Party > Vantrex: CAUGHT! You cocooned a Empyrean Harpy!").isEmpty());
    }

    @Test
    void rareMobCocoonWithoutPrefix() {
        assertEquals(MythologicalMob.MINOS_INQUISITOR,
                DianaLineParser.parseCocoon("CAUGHT! You cocooned a Minos Inquisitor!").orElseThrow().mob());
    }

    @Test
    void lootShareLines() {
        assertEquals("ReZuni", DianaLineParser.parseLootShareLoot("LOOT SHARE You received loot for assisting ReZuni!").orElseThrow());
        assertEquals(MythologicalMob.KING_MINOS,
                DianaLineParser.parseLootShareShards("LOOT SHARE! You received 2 King Minos Shards for assisting Fxbs_!").orElseThrow());
        assertEquals(MythologicalMob.SPHINX,
                DianaLineParser.parseLootShareShards("LOOT SHARE! You received 2 Sphinx Shards for assisting Leckomio1232!").orElseThrow());
        // a Hunting loot share for another shard is no Diana mob
        assertTrue(DianaLineParser.parseLootShareShards("LOOT SHARE! You received 2 Thunder Shards for assisting ReZuni!").isEmpty());
        assertTrue(DianaLineParser.parseLootShareShards("LOOT SHARE You received loot for assisting ReZuni!").isEmpty());
    }

    @Test
    void sinceCountersFollowTheirMob() {
        final DianaCounters c = new DianaCounters();
        c.onMob(MythologicalMob.MINOS_INQUISITOR);
        c.onMob(MythologicalMob.MINOS_INQUISITOR);
        c.onMob(MythologicalMob.SPHINX);
        c.onMob(MythologicalMob.HARPY);
        assertEquals(2, c.since("ENCHANTMENTCHIMERA1", false));
        assertEquals(1, c.since("BRAINFOOD", false));
        assertEquals(4, c.since("DAEDALUSSTICK", false));
        c.onItem("ENCHANTMENT_CHIMERA_1", 1, 5_000_000d, false);
        assertEquals(0, c.since("ENCHANTMENTCHIMERA1", false));
        assertEquals(1, c.count("ENCHANTMENTCHIMERA1", false));
        assertEquals(0.5, c.rate(DianaDropCatalog.find("ENCHANTMENT_CHIMERA_1"), false).orElseThrow());
        assertEquals(5_000_000d, c.itemValue);
    }

    @Test
    void lootShareIsSeparate() {
        final DianaCounters c = new DianaCounters();
        c.onMob(MythologicalMob.MINOS_INQUISITOR);
        c.onLootShareMob(MythologicalMob.KING_MINOS);
        c.onItem("SHIMMERING_WOOL", 1, null, true);
        assertEquals(0, c.count("SHIMMERINGWOOL", false));
        assertEquals(1, c.count("SHIMMERINGWOOL", true));
        assertEquals(1, c.mobs);
        assertEquals(1, c.lootShareMobs);
        assertEquals(0, c.since("SHIMMERINGWOOL", true));
    }

    @Test
    void catalogLookupIgnoresSpelling() {
        assertEquals("Manti-core", DianaDropCatalog.find("MANTI_CORE").displayName());
        assertEquals("Manti-core", DianaDropCatalog.find("Manti-core").displayName());
        assertEquals(DianaDropCatalog.Source.STACKABLE, DianaDropCatalog.find("ENCHANTED_ANCIENT_CLAW").source());
        assertNull(DianaDropCatalog.find("POISONOUS_POTATO"));
    }

    @Test
    void crownConsumesCoinsUntilItHoldsABillion() {
        assertTrue(CrownOfAvarice.isConsuming(true, java.util.OptionalLong.of(482_000_000L)));
        assertTrue(CrownOfAvarice.isConsuming(true, java.util.OptionalLong.empty()));
        assertFalse(CrownOfAvarice.isConsuming(true, java.util.OptionalLong.of(1_000_000_000L)));
        assertFalse(CrownOfAvarice.isConsuming(false, java.util.OptionalLong.of(0)));
    }


    // T040: Diana from chat, lines from the user's logs (2026-12-01/02)

    @Test
    void dianaActivityLines() {
        assertTrue(DianaLineParser.isActivityLine("RARE DROP! You dug out a Griffin Feather!"));
        assertTrue(DianaLineParser.isActivityLine("RARE DROP! You dug out a Mythos Fragment!"));
        assertTrue(DianaLineParser.isActivityLine("Wow! You dug out 10,000 coins!"));
        assertTrue(DianaLineParser.isActivityLine("Couldn't find an appropriate burrow, try again!"));
        assertTrue(DianaLineParser.isActivityLine("Defeat all the burrow defenders in order to dig it!"));
        assertTrue(DianaLineParser.isActivityLine("Defeat all the burrow defenders in order to dig it! (2)"));
        assertTrue(DianaLineParser.isActivityLine("CAUGHT! You cocooned a Empyrean Cretan Bull!"));
        assertTrue(DianaLineParser.isActivityLine("CHARM! You charmed the Empyrean Sphinx and received 3 Sphinx Shards!"));
        assertTrue(DianaLineParser.isActivityLine("Right answer! The Sphinx is intrigued by your superior intellect."));
        assertTrue(DianaLineParser.isActivityLine(
                "Your Empyrean Siamese Lynx strayed too far from it's burrow and has returned..."));
        assertTrue(DianaLineParser.isActivityLine("LOOT SHARE! You received 2 King Minos Shards for assisting Fxbs_!"));
        assertTrue(DianaLineParser.isActivityLine("You dug out a Griffin Burrow! (2/4)"));
    }

    @Test
    void otherLinesAreNotDiana() {
        assertFalse(DianaLineParser.isActivityLine("CAUGHT! You cocooned a Graveyard Zombie!"));
        assertFalse(DianaLineParser.isActivityLine("CAUGHT! You cocooned a Wolf!"));
        assertFalse(DianaLineParser.isActivityLine("CHARM! You charmed the Kindleheart Demon and received 1 Kindleheart Shard!"));
        assertFalse(DianaLineParser.isActivityLine("LOOT SHARE You received loot for assisting Fxbs_!"));
        assertFalse(DianaLineParser.isActivityLine("RARE DROP! Crochet Tiger Plushie (+257 Magic Find)"));
        assertFalse(DianaLineParser.isActivityLine("Party > [MVP++] Vantrex: RARE DROP! You dug out a Griffin Feather!"));
        assertFalse(DianaLineParser.isActivityLine("SLAYER QUEST STARTED!"));
    }

    @Test
    void chatWindowOnlyOnTheHub() {
        final long line = 1_000_000L;
        assertTrue(DianaChatWindow.isActive(true, line, line + DianaChatWindow.WINDOW_MS));
        assertFalse(DianaChatWindow.isActive(true, line, line + DianaChatWindow.WINDOW_MS + 1));
        assertFalse(DianaChatWindow.isActive(false, line, line + 1_000)); // other island or unknown location
        assertFalse(DianaChatWindow.isActive(true, 0, line)); // no line since joining
    }

}
