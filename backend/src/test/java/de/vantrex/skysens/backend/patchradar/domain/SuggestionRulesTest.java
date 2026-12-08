package de.vantrex.skysens.backend.patchradar.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The direction rules and order suggestions on lines taken from real patch notes (see the fixtures). */
class SuggestionRulesTest {

    private final ItemMatcher matcher = ItemMatcher.of(Map.ofEntries(
            Map.entry("POCKET_LIGHTNING_ROD", "Pocket Lightning Rod"),
            Map.entry("ENCHANTED_COPPER_BLOCK", "Enchanted Copper Block"),
            Map.entry("GOLEMHEART_LANTERN", "Golemheart Lantern"),
            Map.entry("COPPER_INGOT", "Copper Ingot"),
            Map.entry("IRON_INGOT", "Iron Ingot"),
            Map.entry("SLIMERALD", "Slimerald"),
            Map.entry("ANDESITE_WHETSTONE", "Andesite Whetstone"),
            Map.entry("GLOSSY_GEMSTONE", "Glossy Gemstone"),
            Map.entry("DEEP_SEA_ORB", "Deep Sea Orb"),
            Map.entry("SIGNAL_ENHANCER", "Signal Enhancer"),
            Map.entry("BOX_OF_JUNK", "Box of Junk"),
            Map.entry("DRAGON_EGG", "Dragon Egg"),
            Map.entry("FIESTA_FLASK", "Fiesta Flask")));

    private List<MarketSignal> line(String text) {
        return SuggestionRules.line(text, 0, matcher);
    }

    private static MarketSignal signal(List<MarketSignal> signals, String id) {
        return signals.stream().filter(s -> s.itemId().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void anIngredientNoLongerNeededFallsAndTheCraftedItemGetsCheaper() {
        List<MarketSignal> signals = line("Reworked the recipe of the Pocket Lightning Rod so that it no longer asks "
                + "for an Enchanted Copper Block");

        assertThat(signal(signals, "ENCHANTED_COPPER_BLOCK").direction()).isEqualTo(Direction.DOWN);
        assertThat(signal(signals, "ENCHANTED_COPPER_BLOCK").confidence()).isEqualTo(0.7);
        assertThat(signal(signals, "POCKET_LIGHTNING_ROD").direction()).isEqualTo(Direction.DOWN);
        assertThat(signal(signals, "POCKET_LIGHTNING_ROD").reason()).startsWith("cheaper to make");
    }

    @Test
    void newIngredientsOfARecipeRise() {
        List<MarketSignal> signals = line("Changed the recipe of the Golemheart Lantern to 3x Golemhearts, 64x Copper "
                + "Ingots, 64x Iron Ingots, and 64x Gold Ingots");

        assertThat(signals).extracting(MarketSignal::itemId).containsExactly("COPPER_INGOT", "IRON_INGOT");
        assertThat(signals).allMatch(s -> s.direction() == Direction.UP);
    }

    @Test
    void sourcesAndDropRates() {
        assertThat(line("Added 1x Slimerald as a reward for completing Chapter III").getFirst().direction())
                .isEqualTo(Direction.DOWN);
        assertThat(line("Increased Glossy Gemstone drop rates:").getFirst().direction()).isEqualTo(Direction.DOWN);
        assertThat(line("Reduced the drop chance of Deep Sea Orb from Phantom Fishers").getFirst().direction())
                .isEqualTo(Direction.UP);
        assertThat(line("Fixed Titanoboas not dropping Box of Junk")).isEmpty();
        assertThat(line("Added Signal Enhancers to the Bazaar").getFirst().direction()).isEqualTo(Direction.DOWN);
        assertThat(line("Golden Dragon Eggs can now be purchased infinite times").getFirst().direction())
                .isEqualTo(Direction.DOWN);
        assertThat(line("Fiesta Flask no longer drops from Sea Creatures").getFirst().direction())
                .isEqualTo(Direction.UP);
    }

    @Test
    void costReducedMeansCheaper() {
        assertThat(line("Significantly reduced the cost of Andesite Whetstones").getFirst())
                .extracting(MarketSignal::direction, MarketSignal::reason)
                .containsExactly(Direction.DOWN, "cheaper to make");
    }

    @Test
    void npcPrice() {
        assertThat(line("Increased the NPC sell price of Copper Ingot").getFirst().direction()).isEqualTo(Direction.UP);
        assertThat(line("Lowered the NPC sell price of Copper Ingot").getFirst().direction())
                .isEqualTo(Direction.DOWN);
    }

    @Test
    void aBugFixWithoutPriceWordingGivesNothing() {
        assertThat(line("Fixed an issue where the Fiesta Flask couldn't go into potion bags")).isEmpty();
    }

    @Test
    void perNoteSignalsCombineAndConflictsAreDropped() {
        PatchNote note = new PatchNote(1, PatchSource.ALPHA, "t", "https://hypixel.net/threads/t.1/", Instant.EPOCH,
                Instant.EPOCH, true, List.of(
                NoteLine.of(null, 0, "Increased Glossy Gemstone drop rates"),
                NoteLine.of(null, 0, "Added Glossy Gemstone as a reward for the quest"),
                NoteLine.of(null, 0, "Increased the drop chance of Copper Ingot"),
                NoteLine.of(null, 0, "Reduced the drop chance of Copper Ingot from zombies")));

        List<MarketSignal> signals = SuggestionRules.note(note, matcher);

        assertThat(signals).singleElement().satisfies(s -> {
            assertThat(s.itemId()).isEqualTo("GLOSSY_GEMSTONE");
            assertThat(s.direction()).isEqualTo(Direction.DOWN);
            // 1 - 0.4 * 0.5 = 0.8, alpha x 0.8
            assertThat(s.confidence()).isEqualTo(0.64);
            assertThat(s.line()).isZero();
        });
    }

    @Test
    void suggestionsOnlyForLiquidBazaarItems() {
        List<MarketSignal> signals = List.of(
                new MarketSignal("UP_ITEM", Direction.UP, 0.6, "now needed", 0),
                new MarketSignal("DOWN_TIGHT", Direction.DOWN, 0.7, "no longer needed", 1),
                new MarketSignal("DOWN_WIDE", Direction.DOWN, 0.5, "new source", 2),
                new MarketSignal("THIN", Direction.UP, 0.9, "now needed", 3),
                new MarketSignal("AUCTION_ONLY", Direction.UP, 0.9, "now needed", 4));
        BazaarMarket market = new BazaarMarket(Map.of(
                "UP_ITEM", new BazaarMarket.Product(105, 100, 10_000, 10_000),
                "DOWN_TIGHT", new BazaarMarket.Product(101, 100, 10_000, 10_000),
                "DOWN_WIDE", new BazaarMarket.Product(150, 100, 10_000, 10_000),
                "THIN", new BazaarMarket.Product(105, 100, 10_000, 5)));

        List<Suggestion> ideas = Suggestions.of(signals, market, 100_000);

        assertThat(ideas).extracting(Suggestion::itemId).containsExactly("DOWN_TIGHT", "UP_ITEM", "DOWN_WIDE");
        assertThat(ideas.get(0)).extracting(Suggestion::action, Suggestion::price)
                .containsExactly(Suggestion.Action.INSTA_SELL, 100.0);
        assertThat(ideas.get(1)).extracting(Suggestion::action, Suggestion::price)
                .containsExactly(Suggestion.Action.BUY_ORDER, 100.1);
        assertThat(ideas.get(2)).extracting(Suggestion::action, Suggestion::price)
                .containsExactly(Suggestion.Action.SELL_OFFER, 149.9);
    }
}
