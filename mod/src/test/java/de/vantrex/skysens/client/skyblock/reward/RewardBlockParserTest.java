package de.vantrex.skysens.client.skyblock.reward;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Blocks from the user's logs (26.1.2 profile), colour codes stripped, as the raw hook gets them line by line. */
class RewardBlockParserTest {

    private static final String BAR = "▬".repeat(64);

    private static List<RewardBlock> feed(String... lines) {
        final RewardBlockParser parser = new RewardBlockParser();
        final List<RewardBlock> blocks = new ArrayList<>();
        long now = 0;
        for (final String line : lines) {
            final RewardBlock block = parser.accept(line, now += 10);
            if (block != null) {
                blocks.add(block);
            }
        }
        final RewardBlock rest = parser.poll(now + RewardBlockParser.TIMEOUT_MS + 1);
        if (rest != null) {
            blocks.add(rest);
        }
        return blocks;
    }

    @Test
    void corpse() {
        // 2026-10-27, the gem glyph is lost in the log and leaves its space
        final List<RewardBlock> blocks = feed(BAR, "  TUNGSTEN CORPSE LOOT! ", "", "  REWARDS",
                "     Fine Peridot Gemstone x12", "    Suspicious Scrap x6", "     Fine Onyx Gemstone x16",
                "    Glacite Powder x12,867", BAR, "[SkyHanni] Profit for Tungsten Corpse: -1.1M");
        assertEquals(1, blocks.size());
        final RewardBlock block = blocks.getFirst();
        assertEquals(RewardBlock.Kind.CORPSE, block.kind());
        assertEquals("TUNGSTEN", block.detail());
        assertEquals(List.of("Fine Peridot Gemstone x12", "Suspicious Scrap x6", "Fine Onyx Gemstone x16",
                "Glacite Powder x12,867"), block.lines());
        assertEquals(new RewardLine.Item("Fine Peridot Gemstone", 12), block.rewards().get(0));
        assertEquals(new RewardLine.Powder("GLACITE", 12_867), block.rewards().get(3));
    }

    @Test
    void corpseWithGlyphs() {
        final RewardBlock block = feed(BAR, "  LAPIS CORPSE LOOT! ", "", "  REWARDS", "    Yellow Goblin Egg",
                "    ☘ Fine Peridot Gemstone x4", "    ☂ Flawed Aquamarine Gemstone x20", "    Glacite Powder x4,034", BAR)
                .getFirst();
        assertEquals("LAPIS", block.detail());
        assertEquals(new RewardLine.Item("Yellow Goblin Egg", 1), block.rewards().get(0));
        assertEquals(new RewardLine.Item("Flawed Aquamarine Gemstone", 20), block.rewards().get(2));
    }

    @Test
    void chestLockpicked() {
        final RewardBlock block = feed(BAR, "  CHEST LOCKPICKED ", "", "  REWARDS", "     Rough Jade Gemstone x24",
                "     Flawed Jade Gemstone", "    Gemstone Powder x122", BAR, "This chest has already been looted.").getFirst();
        assertEquals(RewardBlock.Kind.CHEST_LOCKPICKED, block.kind());
        assertEquals(new RewardLine.Item("Rough Jade Gemstone", 24), block.rewards().get(0));
        assertEquals(new RewardLine.Item("Flawed Jade Gemstone", 1), block.rewards().get(1));
        assertEquals(new RewardLine.Powder("GEMSTONE", 122), block.rewards().get(2));
        final RewardBlock essence = feed(BAR, "  CHEST LOCKPICKED ", "", "  REWARDS",
                "     Rough Sapphire Gemstone x48", "    Diamond Essence", BAR).getFirst();
        assertEquals(new RewardLine.Essence("DIAMOND", 1), essence.rewards().get(1));
    }

    @Test
    void nucleus() {
        final RewardBlock block = feed(BAR, "  CRYSTAL NUCLEUS LOOT BUNDLE ", "", "  REWARDS", "    Divan Fragment",
                "    Jaderald x2", "     Fine Amber Gemstone", "    Gemstone Mixture", "     Flawed Jade Gemstone x46",
                "    Enchanted Book (Lapidary I)", "    Mithril Powder x1,234", BAR).getFirst();
        assertEquals(RewardBlock.Kind.CRYSTAL_NUCLEUS, block.kind());
        assertEquals(7, block.lines().size());
        assertEquals(new RewardLine.Item("Jaderald", 2), block.rewards().get(1));
        assertEquals(new RewardLine.Item("Enchanted Book (Lapidary I)", 1), block.rewards().get(5));
        assertEquals(new RewardLine.Powder("MITHRIL", 1_234), block.rewards().get(6));
    }

    @Test
    void visitorEndsWithTheNextLine() {
        // 2026-07-03
        final List<RewardBlock> blocks = feed("OFFER ACCEPTED with Madame Eleanor Q. Goldsworth III (LEGENDARY)", "",
                "  REWARDS", "    +75 Garden Experience", "    +95.7k Farming XP", "    +299 Copper", "    Flowering Bouquet",
                "[NPC] Madame Eleanor Q. Goldsworth III: Truly Magnificent!");
        assertEquals(1, blocks.size());
        final RewardBlock block = blocks.getFirst();
        assertEquals(RewardBlock.Kind.VISITOR, block.kind());
        assertEquals("Madame Eleanor Q. Goldsworth III", block.detail());
        assertEquals("LEGENDARY", block.rarity());
        assertInstanceOf(RewardLine.Other.class, block.rewards().get(0));
        assertInstanceOf(RewardLine.Other.class, block.rewards().get(1));
        assertEquals(new RewardLine.Copper(299), block.rewards().get(2));
        assertEquals(new RewardLine.Item("Flowering Bouquet", 1), block.rewards().get(3));
    }

    @Test
    void endsOnTimeout() {
        final RewardBlockParser parser = new RewardBlockParser();
        assertNull(parser.accept("OFFER ACCEPTED with Carpenter (RARE)", 0));
        assertNull(parser.accept("    +69 Copper", 10));
        assertNull(parser.poll(1_000));
        assertEquals(RewardBlock.Kind.VISITOR, parser.poll(10 + RewardBlockParser.TIMEOUT_MS + 1).kind());
    }

    @Test
    void otherChatIsNoBlock() {
        assertEquals(0, feed("    indented chat", "REWARDS", "Party > [MVP+] x: OFFER ACCEPTED with Carpenter (RARE)").size());
    }

    @Test
    void rewardLines() {
        assertEquals(new RewardLine.Powder("MITHRIL", 1_500), RewardLine.parse("+1,500 ᠅ Mithril Powder"));
        assertEquals(new RewardLine.Essence("DIAMOND", 20), RewardLine.parse("+20 Diamond Essence"));
        assertEquals(new RewardLine.Essence("GOLD", 3), RewardLine.parse("Gold Essence x3"));
        assertEquals(new RewardLine.Bits(3), RewardLine.parse("+3 Bits"));
        assertEquals(new RewardLine.Item("Fine Flour", 2), RewardLine.parse("Fine Flour x2"));
        assertEquals(new RewardLine.Item("Bob-omb", 1_234), RewardLine.parse("Bob-omb x1,234"));
        assertEquals(95_700, RewardLine.number("95.7k"));
    }


    /** SkyHanni's format (start "  EXCAVATION COMPLETE", items indented by four spaces, green bar), not captured. */
    @Test
    void excavationFromSkyHanniFormat() {
        final List<RewardBlock> blocks = feed(
                "  EXCAVATION COMPLETE ",
                "    Tusk Fossil",
                "    Flawed Peridot Gemstone x40",
                "    Fossil Dust x20",
                "    Glacite Powder x3,500",
                BAR);
        assertEquals(1, blocks.size());
        assertEquals(RewardBlock.Kind.EXCAVATION, blocks.get(0).kind());
        assertEquals(List.of("Tusk Fossil", "Flawed Peridot Gemstone x40", "Fossil Dust x20", "Glacite Powder x3,500"),
                blocks.get(0).lines());
    }
}
