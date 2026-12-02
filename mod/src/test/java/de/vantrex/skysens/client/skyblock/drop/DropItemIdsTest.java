package de.vantrex.skysens.client.skyblock.drop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The chat side and the sack side of a drop must end up with the same id, or the drop is counted twice. */
class DropItemIdsTest {

    private static String chatId(String line) {
        return ChatDropParser.parse(line).orElseThrow().id();
    }

    @Test
    void runeMatchesItsSackEntry() {
        assertEquals(DropItemIds.id("Lavatears Rune I"), chatId("VERY RARE DROP! (◆ Lavatears Rune I) (+323% ✯ Magic Find)"));
    }

    @Test
    void countedDropMatchesItsSackEntry() {
        assertEquals(DropItemIds.id("Enchanted Melon Slice"), chatId("RARE DROP! You dropped 48x Enchanted Melon Slice!"));
        assertEquals(DropItemIds.id("Foul Flesh"), chatId("VERY RARE DROP! (3x Foul Flesh) (+177 Magic Find)"));
    }

    @Test
    void compactMatchesItsSackEntry() {
        assertEquals(DropItemIds.id("Enchanted Hard Stone"), chatId("COMPACT! You found an Enchanted Hard Stone!"));
    }

    @Test
    void countsBeforeAndAfter() {
        assertEquals(new DropItemIds.ItemCount("SAFARI_ESSENCE", "Safari Essence", 12), DropItemIds.parse("Safari Essence x12"));
        assertEquals(new DropItemIds.ItemCount("FOUL_FLESH", "Foul Flesh", 3), DropItemIds.parse("3x Foul Flesh"));
        assertEquals("ENCHANTMENT_ULTIMATE_WISE_5", DropItemIds.parse("Enchanted Book (Ultimate Wise V)").id());
        assertEquals("BALS_SHARD", DropItemIds.id("Bal's Shard"));
    }

}
