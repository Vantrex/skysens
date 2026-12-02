package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.drop.SackDropResolver.SackDrop;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link #realDianaCapture()} is a real hover (user capture); the other summaries are shaped like the user's
 * post-rework logs (real totals, per-item split following the format {@code SackMessage} parses).
 */
class SackDropResolverTest {

    private static final Function<String, OptionalDouble> NO_PRICES = name -> OptionalDouble.empty();

    /**
     * "[Sacks] +111 items, -160 items. (Last 9s.)" with the captured "Added items" hover (2026-12-03, Diana). The
     * "Removed items" hover wasn't captured; its total is 160, one Enchanted Ancient Claw's worth of Ancient Claws.
     * It also shows the gross listing: the 74 claws that dropped are added although claws were compacted away.
     */
    @Test
    void realDianaCapture() {
        final List<SackItem> added = List.of(item(74, "Ancient Claw", "Events Sack"),
                item(1, "Enchanted Ancient Claw", "Events Sack"), item(36, "Enchanted Gold Ingot", "Enchanted Mining Sack"));
        final List<SackItem> removed = List.of(item(160, "Ancient Claw", "Events Sack"));
        final List<SackDrop> expected = List.of(new SackDrop("Ancient Claw", 74), new SackDrop("Enchanted Gold Ingot", 36));
        assertEquals(expected, SackDropResolver.resolve(added, removed, NO_PRICES));
        assertEquals(expected, SackDropResolver.resolve(added, removed,
                prices(Map.of("Ancient Claw", 400.0, "Enchanted Ancient Claw", 66_956.4, "Enchanted Gold Ingot", 800.0))));
    }

    private static Function<String, OptionalDouble> prices(Map<String, Double> prices) {
        return name -> prices.containsKey(name) ? OptionalDouble.of(prices.get(name)) : OptionalDouble.empty();
    }

    private static SackItem item(int amount, String name, String sack) {
        return new SackItem(name, amount, sack);
    }

    @Test
    void withoutRemovalsEverythingIsADrop() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(27, "Gabagool Distillate", "Combat Sack"), item(5, "Ender Pearl", "Combat Sack")),
                List.of(), NO_PRICES);
        assertEquals(List.of(new SackDrop("Gabagool Distillate", 27), new SackDrop("Ender Pearl", 5)), drops);
    }

    @Test
    void compactionInTheSameSummaryIsNotADrop() {
        // "[Sacks] +632 items, -540 items. (Last 26s.)", Voidgloom: 540 pearls compacted into 27 Enchanted Ender Pearls
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(600, "Ender Pearl", "Combat Sack"), item(27, "Enchanted Ender Pearl", "Combat Sack"),
                        item(5, "Null Sphere", "Combat Sack")),
                List.of(item(540, "Ender Pearl", "Combat Sack")),
                prices(Map.of("Ender Pearl", 10.0, "Enchanted Ender Pearl", 210.0, "Null Sphere", 3_000.0)));
        assertEquals(List.of(new SackDrop("Ender Pearl", 600), new SackDrop("Null Sphere", 5)), drops);
    }

    @Test
    void laterCompactionOfEarlierDropsIsNotADrop() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(34, "Enchanted Hard Stone", "Mining Sack")),
                List.of(item(19_584, "Hard Stone", "Mining Sack")),
                prices(Map.of("Hard Stone", 2.0, "Enchanted Hard Stone", 1_150.0)));
        assertTrue(drops.isEmpty(), drops.toString());
    }

    @Test
    void withoutPricesTheTierWordsDecide() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(1, "Enchanted Hard Stone", "Mining Sack"), item(300, "Hard Stone", "Mining Sack")),
                List.of(item(576, "Hard Stone", "Mining Sack")), NO_PRICES);
        assertEquals(List.of(new SackDrop("Hard Stone", 300)), drops);
    }

    @Test
    void withdrawalDoesNotEatUnrelatedDrops() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(120, "Titanium", "Mining Sack")),
                List.of(item(64, "Mithril", "Mining Sack")), NO_PRICES);
        assertEquals(List.of(new SackDrop("Titanium", 120)), drops);
    }

    @Test
    void lowerTierIsNeverACompactionOutput() {
        // taking Enchanted Gold Ingots out while mining Gold Ingots
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(200, "Gold Ingot", "Mining Sack")),
                List.of(item(64, "Enchanted Gold Ingot", "Mining Sack")), NO_PRICES);
        assertEquals(List.of(new SackDrop("Gold Ingot", 200)), drops);
    }

    @Test
    void secondTierCompaction() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(1, "Enchanted Gold Block", "Mining Sack"), item(200, "Gold Ingot", "Mining Sack")),
                List.of(item(160, "Enchanted Gold Ingot", "Mining Sack")),
                prices(Map.of("Gold Ingot", 5.0, "Enchanted Gold Ingot", 800.0, "Enchanted Gold Block", 128_000.0)));
        assertEquals(List.of(new SackDrop("Gold Ingot", 200)), drops);
    }

    @Test
    void secondTierWithSameTierWordsNeedsPrices() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(1, "Enchanted Sugar Cane", "Agronomy Sack")),
                List.of(item(160, "Enchanted Sugar", "Agronomy Sack")),
                prices(Map.of("Enchanted Sugar", 600.0, "Enchanted Sugar Cane", 96_000.0)));
        assertTrue(drops.isEmpty(), drops.toString());
    }

    @Test
    void sameTierWordsWithoutPricesCountAsCompaction() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(1, "Enchanted Sugar Cane", "Agronomy Sack"), item(500, "Sugar Cane", "Agronomy Sack")),
                List.of(item(160, "Enchanted Sugar", "Agronomy Sack")), NO_PRICES);
        assertEquals(List.of(new SackDrop("Sugar Cane", 500)), drops);
    }

    @Test
    void gemstoneTiers() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(2, "Flawed Ruby Gemstone", "Gemstone Sack"), item(150, "Rough Ruby Gemstone", "Gemstone Sack"),
                        item(10, "Rough Jade Gemstone", "Gemstone Sack")),
                List.of(item(160, "Rough Ruby Gemstone", "Gemstone Sack")), NO_PRICES);
        assertEquals(List.of(new SackDrop("Rough Ruby Gemstone", 150), new SackDrop("Rough Jade Gemstone", 10)), drops);
    }

    @Test
    void moreThanTheRemovedValueCanMakeIsADrop() {
        // 20 pearls make 1 Enchanted Ender Pearl; with 2x tolerance at most 2 of the 5 are compaction output
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(5, "Enchanted Ender Pearl", "Combat Sack")),
                List.of(item(20, "Ender Pearl", "Combat Sack")),
                prices(Map.of("Ender Pearl", 10.0, "Enchanted Ender Pearl", 200.0)));
        assertEquals(List.of(new SackDrop("Enchanted Ender Pearl", 3)), drops);
    }

    @Test
    void sameItemOnSeveralLinesAddsUp() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(10, "Mithril", "Mining Sack"), item(5, "Mithril", "Large Mining Sack")),
                List.of(), NO_PRICES);
        assertEquals(List.of(new SackDrop("Mithril", 15)), drops);
    }

    @Test
    void relatedNames() {
        assertTrue(SackDropResolver.related("Hard Stone", "Enchanted Hard Stone"));
        assertTrue(SackDropResolver.related("Enchanted Hard Stone", "Concentrated Stone"));
        assertTrue(SackDropResolver.related("Enchanted Gold Ingot", "Enchanted Gold Block"));
        assertTrue(SackDropResolver.related("Iron Ingot", "Enchanted Iron"));
        assertTrue(SackDropResolver.related("Slimeball", "Enchanted Slime Block"));
        assertTrue(SackDropResolver.related("Wheat", "Hay Bale"));
        assertTrue(SackDropResolver.related("Sugar Cane", "Enchanted Sugar"));
        assertTrue(SackDropResolver.related("Ender Pearl", "Enchanted Eye of Ender"));
        assertTrue(SackDropResolver.related("Rough Ruby Gemstone", "Flawed Ruby Gemstone"));
        assertFalse(SackDropResolver.related("Rough Ruby Gemstone", "Flawed Jade Gemstone"));
        assertFalse(SackDropResolver.related("Oak Log", "Enchanted Spruce Log"));
        assertFalse(SackDropResolver.related("Gold Ingot", "Enchanted Iron"));
        assertFalse(SackDropResolver.related("Red Mushroom", "Enchanted Brown Mushroom"));
        assertFalse(SackDropResolver.related("Mithril", "Titanium"));
    }

}
