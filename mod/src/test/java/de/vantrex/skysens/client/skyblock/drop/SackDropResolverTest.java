package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu;
import de.vantrex.skysens.client.skyblock.compactor.CompactorSettings;
import de.vantrex.skysens.client.skyblock.drop.SackDropResolver.SackDrop;
import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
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
    void moreThanTheRemovedAmountCanMakeIsADrop() {
        // 20 pearls make exactly 1 Enchanted Ender Pearl, the other 4 are drops
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(5, "Enchanted Ender Pearl", "Combat Sack")),
                List.of(item(20, "Ender Pearl", "Combat Sack")),
                prices(Map.of("Ender Pearl", 10.0, "Enchanted Ender Pearl", 200.0)));
        assertEquals(List.of(new SackDrop("Enchanted Ender Pearl", 4)), drops);
    }

    @Test
    void withoutAFittingRatioTheValueCapApplies() {
        // 30 removed is no multiple of 20 (price ratio 20): at most 2x the removed value, ceil(2 * 300 / 200) = 3
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(5, "Enchanted Ender Pearl", "Combat Sack")),
                List.of(item(30, "Ender Pearl", "Combat Sack")),
                prices(Map.of("Ender Pearl", 10.0, "Enchanted Ender Pearl", 200.0)));
        assertEquals(List.of(new SackDrop("Enchanted Ender Pearl", 2)), drops);
    }

    // T042. Real "[Sacks]" lines of the user's log (2026-12-02, Diana) and the prices of that day. The logs don't hold
    // the hovers, so the per-item split is RECONSTRUCTED from the recorded drop.item events of the same summary and
    // the drop sizes seen in summaries without removal (Enchanted Ancient Claws drop as 1, 2 or 4).
    private static final Function<String, OptionalDouble> DIANA_PRICES = prices(Map.of("Ancient Claw", 174.7,
            "Enchanted Ancient Claw", 30_700.0, "Enchanted Gold Ingot", 470.0, "Enchanted Gold Block", 75_000.0));

    /** "[Sacks] +133 items, -160 items. (Last 5s.)": 4 Enchanted Ancient Claws dropped, 1 more came from 160 claws. */
    @Test
    void enchantedClawDropNextToOneCompaction() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(96, "Ancient Claw", "Events Sack"), item(5, "Enchanted Ancient Claw", "Events Sack"),
                        item(32, "Enchanted Gold Ingot", "Enchanted Mining Sack")),
                List.of(item(160, "Ancient Claw", "Events Sack")), DIANA_PRICES);
        assertEquals(List.of(new SackDrop("Ancient Claw", 96), new SackDrop("Enchanted Ancient Claw", 4),
                new SackDrop("Enchanted Gold Ingot", 32)), drops);
    }

    /** "[Sacks] +41 items, -160 items. (Last 5s.)": no drop, only the compaction. */
    @Test
    void enchantedClawFromCompactionOnly() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(24, "Ancient Claw", "Events Sack"), item(1, "Enchanted Ancient Claw", "Events Sack"),
                        item(16, "Enchanted Gold Ingot", "Enchanted Mining Sack")),
                List.of(item(160, "Ancient Claw", "Events Sack")), DIANA_PRICES);
        assertEquals(List.of(new SackDrop("Ancient Claw", 24), new SackDrop("Enchanted Gold Ingot", 16)), drops);
    }

    /** A "-160 items" summary with one dropped Enchanted Ancient Claw: it is no longer lost. */
    @Test
    void singleEnchantedClawDropNextToOneCompaction() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(24, "Ancient Claw", "Events Sack"), item(2, "Enchanted Ancient Claw", "Events Sack"),
                        item(16, "Enchanted Gold Ingot", "Enchanted Mining Sack")),
                List.of(item(160, "Ancient Claw", "Events Sack")), DIANA_PRICES);
        assertEquals(List.of(new SackDrop("Ancient Claw", 24), new SackDrop("Enchanted Ancient Claw", 1),
                new SackDrop("Enchanted Gold Ingot", 16)), drops);
    }

    /** "[Sacks] +198 items, -320 items. (Last 5s.)": claws and gold compacted once each, 4 claws dropped. */
    @Test
    void clawAndGoldCompactedInOneSummary() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(128, "Ancient Claw", "Events Sack"), item(5, "Enchanted Ancient Claw", "Events Sack"),
                        item(64, "Enchanted Gold Ingot", "Enchanted Mining Sack"),
                        item(1, "Enchanted Gold Block", "Enchanted Mining Sack")),
                List.of(item(160, "Ancient Claw", "Events Sack"), item(160, "Enchanted Gold Ingot", "Enchanted Mining Sack")),
                DIANA_PRICES);
        assertEquals(List.of(new SackDrop("Ancient Claw", 128), new SackDrop("Enchanted Ancient Claw", 4),
                new SackDrop("Enchanted Gold Ingot", 64)), drops);
    }

    /**
     * The compactor settings don't matter, only the summary does. The 25% threshold is a player setting: with it the
     * sack's backlog is compacted (more removed than added), without it only what just came in, and with the compactor
     * off nothing is removed. Constructed summaries, the same drop each time: 200 claws and 2 Enchanted Ancient Claws.
     */
    @Test
    void anyCompactorSettingGivesTheSameDrops() {
        final List<SackDrop> expected = List.of(new SackDrop("Ancient Claw", 200), new SackDrop("Enchanted Ancient Claw", 2));
        // compactor off: no removal
        assertEquals(expected, SackDropResolver.resolve(
                List.of(item(200, "Ancient Claw", "Events Sack"), item(2, "Enchanted Ancient Claw", "Events Sack")),
                List.of(), DIANA_PRICES));
        // no threshold: 160 of the 200 new claws compacted at once, 40 stay in the sack
        assertEquals(expected, SackDropResolver.resolve(
                List.of(item(200, "Ancient Claw", "Events Sack"), item(3, "Enchanted Ancient Claw", "Events Sack")),
                List.of(item(160, "Ancient Claw", "Events Sack")), DIANA_PRICES));
        // threshold just crossed with a backlog: more removed than added
        assertEquals(expected, SackDropResolver.resolve(
                List.of(item(200, "Ancient Claw", "Events Sack"), item(6, "Enchanted Ancient Claw", "Events Sack")),
                List.of(item(640, "Ancient Claw", "Events Sack")), DIANA_PRICES));
    }

    /** "-480 items": three compactions of claws. */
    @Test
    void severalClawCompactions() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(7, "Enchanted Ancient Claw", "Events Sack")),
                List.of(item(480, "Ancient Claw", "Events Sack")), DIANA_PRICES);
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 4)), drops);
    }

    // Recipes as CompactionRecipes reads them from the NEU item repo.
    private static final CompactionRecipes RECIPES = CompactionRecipes.of(List.of(
            new CompactionRecipes.Recipe("Enchanted Ancient Claw", "Ancient Claw", 160),
            new CompactionRecipes.Recipe("Enchanted Gold Ingot", "Gold Ingot", 160),
            new CompactionRecipes.Recipe("Enchanted Gold Block", "Enchanted Gold Ingot", 160),
            new CompactionRecipes.Recipe("Enchanted Ender Pearl", "Ender Pearl", 20)));

    /** The reconstructed "[Sacks] +198 items, -320 items." again: with recipes no prices are needed. */
    @Test
    void recipesMakeItExactWithoutPrices() {
        final List<SackItem> added = List.of(item(128, "Ancient Claw", "Events Sack"), item(5, "Enchanted Ancient Claw", "Events Sack"),
                item(64, "Enchanted Gold Ingot", "Enchanted Mining Sack"), item(1, "Enchanted Gold Block", "Enchanted Mining Sack"));
        final List<SackItem> removed = List.of(item(160, "Ancient Claw", "Events Sack"),
                item(160, "Enchanted Gold Ingot", "Enchanted Mining Sack"));
        final List<SackDrop> expected = List.of(new SackDrop("Ancient Claw", 128), new SackDrop("Enchanted Ancient Claw", 4),
                new SackDrop("Enchanted Gold Ingot", 64));
        assertEquals(expected, SackDropResolver.resolve(added, removed, NO_PRICES, RECIPES));
        assertEquals(expected, SackDropResolver.resolve(added, removed, DIANA_PRICES, RECIPES));
    }

    /** Bazaar prices far off the recipe (here 3x): the price snap alone would miss, the recipe doesn't care. */
    @Test
    void recipesDoNotDependOnPrices() {
        final Function<String, OptionalDouble> odd = prices(Map.of("Ancient Claw", 60.0, "Enchanted Ancient Claw", 30_700.0));
        final List<SackItem> added = List.of(item(5, "Enchanted Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(320, "Ancient Claw", "Events Sack"));
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 3)), SackDropResolver.resolve(added, removed, odd, RECIPES));
    }

    /** With a recipe only its input counts: Gold Ingots taken out don't explain an Enchanted Gold Block. */
    @Test
    void onlyTheRecipeInputCounts() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(1, "Enchanted Gold Block", "Enchanted Mining Sack")),
                List.of(item(640, "Gold Ingot", "Mining Sack")), NO_PRICES, RECIPES);
        assertEquals(List.of(new SackDrop("Enchanted Gold Block", 1)), drops);
    }

    /** "-165": 160 compacted and 5 taken out. No whole recipes, so the previous rules decide (price snap fails, cap 2). */
    @Test
    void removedAmountThatIsNoMultipleFallsBack() {
        final List<SackDrop> drops = SackDropResolver.resolve(
                List.of(item(5, "Enchanted Ancient Claw", "Events Sack")),
                List.of(item(165, "Ancient Claw", "Events Sack")), DIANA_PRICES, RECIPES);
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 3)), drops);
    }

    /** An item the recipes don't know (repo not loaded, new item) is handled as without recipes. */
    @Test
    void itemWithoutRecipeFallsBack() {
        final List<SackItem> added = List.of(item(34, "Enchanted Hard Stone", "Mining Sack"));
        final List<SackItem> removed = List.of(item(19_584, "Hard Stone", "Mining Sack"));
        final Function<String, OptionalDouble> prices = prices(Map.of("Hard Stone", 2.0, "Enchanted Hard Stone", 1_150.0));
        assertTrue(SackDropResolver.resolve(added, removed, prices, RECIPES).isEmpty());
        assertTrue(SackDropResolver.resolve(added, removed, prices, CompactionRecipes.EMPTY).isEmpty());
    }

    @Test
    void compactionRatios() {
        assertEquals(160, SackDropResolver.compactionRatio(160, 30_700.0 / 174.7));
        assertEquals(160, SackDropResolver.compactionRatio(320, 250.0));
        assertEquals(20, SackDropResolver.compactionRatio(540, 21.0));
        assertEquals(576, SackDropResolver.compactionRatio(19_584, 575.0));
        // not a multiple of the ratio the prices point at
        assertEquals(0, SackDropResolver.compactionRatio(100, 176.0));
        // prices too far from every ratio that divides the amount
        assertEquals(0, SackDropResolver.compactionRatio(160, 2_000.0));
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


    // --- compactor settings read from the menu (T044) ---

    private static final CompactionRecipes CLAW_RECIPE = CompactionRecipes.of(
            List.of(new CompactionRecipes.Recipe("Enchanted Ancient Claw", "Ancient Claw", 160)));

    private static CompactorSettings clawCompaction(CompactorMenu.State state) {
        return CompactorSettings.fromStates(Map.of("Enchanted Ancient Claw", state), List.of());
    }

    @Test
    void switchedOffOutputIsAlwaysADrop() {
        // 100 claws withdrawn (no multiple of 160), 1 Enchanted Ancient Claw dropped: without the setting the cap
        // makes it compaction output, with compaction switched off it is a drop
        final List<SackItem> added = List.of(item(1, "Enchanted Ancient Claw", "Events Sack"), item(30, "Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(100, "Ancient Claw", "Events Sack"));
        assertEquals(List.of(new SackDrop("Ancient Claw", 30)), SackDropResolver.resolve(added, removed, NO_PRICES, CompactionRecipes.EMPTY));
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 1), new SackDrop("Ancient Claw", 30)),
                SackDropResolver.resolve(added, removed, NO_PRICES, CLAW_RECIPE, clawCompaction(CompactorMenu.State.DISABLED)));
        assertTrue(SackDropResolver.contradictedSettings(added, removed, CLAW_RECIPE, clawCompaction(CompactorMenu.State.DISABLED)).isEmpty());
    }

    @Test
    void switchedOffWithoutRecipeTrustsTheSetting() {
        final List<SackItem> added = List.of(item(1, "Enchanted Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(100, "Ancient Claw", "Events Sack"));
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 1)),
                SackDropResolver.resolve(added, removed, NO_PRICES, CompactionRecipes.EMPTY, clawCompaction(CompactorMenu.State.DISABLED)));
    }

    @Test
    void switchedOffButWholeRecipesRemovedIgnoresTheSetting() {
        // the menu said off, the summary compacts 160 claws into 1: the setting may be stale, the recipe rules apply
        final List<SackItem> added = List.of(item(74, "Ancient Claw", "Events Sack"), item(1, "Enchanted Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(160, "Ancient Claw", "Events Sack"));
        final CompactorSettings off = clawCompaction(CompactorMenu.State.DISABLED);
        assertEquals(List.of(new SackDrop("Ancient Claw", 74)), SackDropResolver.resolve(added, removed, NO_PRICES, CLAW_RECIPE, off));
        assertEquals(Set.of("Enchanted Ancient Claw"), SackDropResolver.contradictedSettings(added, removed, CLAW_RECIPE, off));
    }

    @Test
    void switchedOnOrUnknownIsTheRecipeLogic() {
        final List<SackItem> added = List.of(item(74, "Ancient Claw", "Events Sack"), item(5, "Enchanted Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(160, "Ancient Claw", "Events Sack"));
        final List<SackDrop> expected = List.of(new SackDrop("Ancient Claw", 74), new SackDrop("Enchanted Ancient Claw", 4));
        assertEquals(expected, SackDropResolver.resolve(added, removed, NO_PRICES, CLAW_RECIPE, clawCompaction(CompactorMenu.State.ENABLED)));
        assertEquals(expected, SackDropResolver.resolve(added, removed, NO_PRICES, CLAW_RECIPE, CompactorSettings.UNKNOWN));
        assertEquals(expected, SackDropResolver.resolve(added, removed, NO_PRICES, CLAW_RECIPE));
    }

    @Test
    void loreRecipeOverridesTheNeuRecipe() {
        // a (made-up) wrong NEU amount of 80 would make 320 claws 4 outputs; the menu lore says 160
        final CompactionRecipes neu = CompactionRecipes.of(List.of(new CompactionRecipes.Recipe("Enchanted Ancient Claw", "Ancient Claw", 80)));
        final CompactorSettings lore = CompactorSettings.fromStates(Map.of(),
                List.of(new CompactionRecipes.Recipe("Enchanted Ancient Claw", "Ancient Claw", 160)));
        final List<SackItem> added = List.of(item(5, "Enchanted Ancient Claw", "Events Sack"));
        final List<SackItem> removed = List.of(item(320, "Ancient Claw", "Events Sack"));
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 1)), SackDropResolver.resolve(added, removed, NO_PRICES, neu));
        assertEquals(List.of(new SackDrop("Enchanted Ancient Claw", 3)),
                SackDropResolver.resolve(added, removed, NO_PRICES, lore.applyTo(neu), lore));
    }
}
