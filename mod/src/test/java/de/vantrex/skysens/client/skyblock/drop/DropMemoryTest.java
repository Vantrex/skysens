package de.vantrex.skysens.client.skyblock.drop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DropMemoryTest {

    @Test
    void chatDropUsesUpItsSackEntry() {
        final DropMemory memory = new DropMemory();
        memory.remember("ENCHANTED_HARD_STONE", 1, 0);
        assertEquals(34, memory.subtract("ENCHANTED_HARD_STONE", 35, 10_000));
        // used up: the next summary counts in full
        assertEquals(5, memory.subtract("ENCHANTED_HARD_STONE", 5, 20_000));
    }

    @Test
    void partialUseKeepsTheRest() {
        final DropMemory memory = new DropMemory();
        memory.remember("FOUL_FLESH", 3, 0);
        assertEquals(0, memory.subtract("FOUL_FLESH", 2, 1_000));
        assertEquals(0, memory.subtract("FOUL_FLESH", 1, 2_000));
        assertEquals(1, memory.subtract("FOUL_FLESH", 1, 3_000));
    }

    @Test
    void repeatedDropsAddUp() {
        final DropMemory memory = new DropMemory();
        memory.remember("ENCHANTED_GOLD_INGOT", 1, 0);
        memory.remember("ENCHANTED_GOLD_INGOT", 1, 100);
        assertEquals(1, memory.subtract("ENCHANTED_GOLD_INGOT", 3, 5_000));
    }

    @Test
    void forgetsAfterTheMemoryTime() {
        final DropMemory memory = new DropMemory();
        memory.remember("NETHER_STAR", 1, 0);
        assertEquals(1, memory.subtract("NETHER_STAR", 1, DropMemory.MEMORY_MS + 1));
    }

    @Test
    void otherItemsAreUntouched() {
        final DropMemory memory = new DropMemory();
        memory.remember("NETHER_STAR", 1, 0);
        assertEquals(4, memory.subtract("ENDER_PEARL", 4, 1_000));
        assertEquals(0, memory.subtract("NETHER_STAR", 1, 1_000));
    }

    /** A reward block or Pristine gem only matches the summary covering it, never gems mined after it. */
    @Test
    void windowBoundDropOnlyMatchesItsSummary() {
        final DropMemory memory = new DropMemory();
        memory.rememberInWindow("ROUGH_SAPPHIRE_GEMSTONE", 48, 0);
        // a summary 40 s later covering only the last 10 s doesn't contain the chest
        assertEquals(30, memory.subtract("ROUGH_SAPPHIRE_GEMSTONE", 30, 40_000, 10_000));
        // one covering it does
        assertEquals(2, memory.subtract("ROUGH_SAPPHIRE_GEMSTONE", 50, 20_000, 20_000));
    }

    @Test
    void windowBoundDropAllowsSlack() {
        final DropMemory memory = new DropMemory();
        memory.rememberInWindow("FLAWED_JADE_GEMSTONE", 21, 1_000);
        assertEquals(0, memory.subtract("FLAWED_JADE_GEMSTONE", 21, 1_000 + 5_000 + DropMemory.WINDOW_SLACK_MS, 5_000));
    }

    @Test
    void openDropIgnoresTheWindow() {
        final DropMemory memory = new DropMemory();
        memory.remember("NETHER_STAR", 1, 0);
        assertEquals(0, memory.subtract("NETHER_STAR", 1, 40_000, 5_000));
    }

}
