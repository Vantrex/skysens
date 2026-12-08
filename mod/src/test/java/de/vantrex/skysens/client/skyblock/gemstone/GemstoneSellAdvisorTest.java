package de.vantrex.skysens.client.skyblock.gemstone;

import de.vantrex.skysens.client.skyblock.gemstone.GemstoneSellAdvisor.Plan;
import de.vantrex.skysens.client.skyblock.gemstone.GemstoneSellAdvisor.Target;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GemstoneSellAdvisorTest {

    private static final double TAX = 0.0125;

    /** Prices by id; prices of Ruby as seen on 2026-12-08 (NPC from Hypixel's item list, bazaar rounded). */
    private static final class TestPrices implements GemstoneSellAdvisor.Prices {
        final Map<String, Double> npc = new HashMap<>();
        final Map<String, Double> insta = new HashMap<>();
        final Map<String, Double> offer = new HashMap<>();
        Double crystal;

        TestPrices ruby() {
            this.npc.putAll(Map.of("ROUGH_RUBY_GEM", 3.0, "FLAWED_RUBY_GEM", 240.0, "FINE_RUBY_GEM", 19_200.0, "FLAWLESS_RUBY_GEM", 1_536_000.0));
            this.insta.putAll(Map.of("ROUGH_RUBY_GEM", 1.2, "FLAWED_RUBY_GEM", 207.0, "FINE_RUBY_GEM", 20_000.0,
                    "FLAWLESS_RUBY_GEM", 1_747_796.0, "PERFECT_RUBY_GEM", 14_333_096.0));
            this.offer.putAll(Map.of("ROUGH_RUBY_GEM", 6.27, "FLAWED_RUBY_GEM", 484.0, "FINE_RUBY_GEM", 22_740.0,
                    "FLAWLESS_RUBY_GEM", 1_916_718.0, "PERFECT_RUBY_GEM", 18_910_625.0));
            return this;
        }

        @Override
        public @NotNull OptionalDouble npc(@NotNull String id) {
            return of(this.npc.get(id));
        }

        @Override
        public @NotNull OptionalDouble instaSell(@NotNull String id) {
            return of(this.insta.get(id));
        }

        @Override
        public @NotNull OptionalDouble sellOffer(@NotNull String id) {
            return of(this.offer.get(id));
        }

        @Override
        public @NotNull OptionalDouble crystal(@NotNull String gem) {
            return of(this.crystal);
        }

        private static OptionalDouble of(Double value) {
            return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
        }
    }

    @Test
    void tierEquivalentsFollowTheRecipes() {
        // the sack lore prints these as the bracket numbers: 1 Flawed = 80 Rough, Fine = 6,400, ...
        assertEquals(1, GemstoneTier.ROUGH.roughEquivalent());
        assertEquals(80, GemstoneTier.FLAWED.roughEquivalent());
        assertEquals(6_400, GemstoneTier.FINE.roughEquivalent());
        assertEquals(512_000, GemstoneTier.FLAWLESS.roughEquivalent());
        assertEquals(5 * 512_000, GemstoneTier.PERFECT.roughEquivalent());
        assertEquals("FLAWED_RUBY_GEM", GemstoneTier.FLAWED.itemId("RUBY"));
    }

    @Test
    void perfectWithoutCrystalPriceIsShownFlaggedAndFollowedByTheBestLowerOption() {
        final List<GemstoneSellAdvisor.PerRough> options = GemstoneSellAdvisor.perRough("RUBY", new TestPrices().ruby(), TAX);
        // no crystal price: Perfect wins instant (5.6/Rough) and offer (7.39/Rough), both flagged; the best lower option follows
        assertEquals(3, options.size());
        assertEquals(GemstoneTier.PERFECT, options.get(0).tier());
        assertEquals(Target.SELL_OFFER, options.get(0).target());
        assertTrue(options.get(0).crystalMissing());
        assertEquals(18_910_625.0 * (1 - TAX) / GemstoneTier.PERFECT.roughEquivalent(), options.get(0).coins(), 1e-9);
        assertEquals(GemstoneTier.PERFECT, options.get(1).tier());
        assertEquals(Target.INSTA_SELL, options.get(1).target());
        assertEquals(GemstoneTier.ROUGH, options.get(2).tier());
        assertEquals(Target.SELL_OFFER, options.get(2).target());
        assertTrue(!options.get(2).crystalMissing());
    }

    @Test
    void crystalPriceIsSubtractedFromPerfectAndOnlyTheBestInstantAndOfferRemain() {
        final TestPrices prices = new TestPrices().ruby();
        prices.crystal = 10_000_000.0;
        final List<GemstoneSellAdvisor.PerRough> options = GemstoneSellAdvisor.perRough("RUBY", prices, TAX);
        // Perfect after the crystal: insta 1.62/Rough (loses to Flawless 3.37), offer 3.39/Rough (loses to Rough 6.19)
        assertEquals(2, options.size());
        assertEquals(Target.SELL_OFFER, options.get(0).target());
        assertEquals(GemstoneTier.ROUGH, options.get(0).tier());
        assertEquals(Target.INSTA_SELL, options.get(1).target());
        assertEquals(GemstoneTier.FLAWLESS, options.get(1).tier());
        assertEquals(1_747_796.0 * (1 - TAX) / GemstoneTier.FLAWLESS.roughEquivalent(), options.get(1).coins(), 1e-9);
    }

    @Test
    void perfectBelowTheCrystalIsNotShown() {
        final TestPrices prices = new TestPrices();
        prices.insta.put("PERFECT_RUBY_GEM", 1_000_000.0);
        prices.crystal = 2_000_000.0;
        assertTrue(GemstoneSellAdvisor.perRough("RUBY", prices, TAX).isEmpty());
    }

    @Test
    void perfectCraftedFromStockIsFlaggedWithoutCrystalPriceAndFollowedByTheBestLowerPlan() {
        // 400 Fine -> 5 Flawless -> 1 Perfect (1 crystal)
        final List<Plan> plans = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 0, 0, 400), new TestPrices().ruby(), TAX);
        assertEquals(GemstoneTier.PERFECT, plans.get(0).tier());
        assertEquals(1, plans.get(0).crystals());
        assertTrue(plans.get(0).crystalMissing());
        assertEquals(18_910_625.0 * (1 - TAX), plans.get(0).coins(), 1e-6);
        assertTrue(plans.stream().anyMatch(p -> !p.isPerfect()));
    }

    @Test
    void perfectPlanHasTheCrystalSubtractedAndLosesWhenTooExpensive() {
        final TestPrices prices = new TestPrices().ruby();
        prices.crystal = 10_000_000.0;
        final List<Plan> plans = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 0, 0, 400), prices, TAX);
        assertTrue(plans.stream().noneMatch(Plan::isPerfect)); // 14.3M - 10M < 5 Flawless sold as they are
        prices.crystal = 100_000.0;
        final Plan top = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 0, 0, 400), prices, TAX).get(0);
        assertEquals(GemstoneTier.PERFECT, top.tier());
        assertEquals(18_910_625.0 * (1 - TAX) - 100_000.0, top.coins(), 1e-6);
        assertTrue(!top.crystalMissing());
    }

    @Test
    void instaSellBelowNpcIsHiddenButSellOfferAboveIsShown() {
        final TestPrices prices = new TestPrices();
        prices.npc.put("ROUGH_RUBY_GEM", 3.0);
        prices.insta.put("ROUGH_RUBY_GEM", 1.2);
        prices.offer.put("ROUGH_RUBY_GEM", 6.27);
        final List<GemstoneSellAdvisor.PerRough> options = GemstoneSellAdvisor.perRough("RUBY", prices, TAX);
        assertEquals(List.of(Target.SELL_OFFER, Target.NPC), options.stream().map(GemstoneSellAdvisor.PerRough::target).toList());
    }

    @Test
    void sellOfferBelowNpcIsHiddenToo() {
        final TestPrices prices = new TestPrices();
        prices.npc.put("ROUGH_RUBY_GEM", 3.0);
        prices.offer.put("ROUGH_RUBY_GEM", 3.02); // 3.02 - 1.25% tax = 2.98 < 3
        assertEquals(List.of(Target.NPC), GemstoneSellAdvisor.perRough("RUBY", prices, TAX).stream().map(GemstoneSellAdvisor.PerRough::target).toList());
    }

    @Test
    void taxIsSubtractedFromTheBazaarOnly() {
        final TestPrices prices = new TestPrices();
        prices.npc.put("ROUGH_RUBY_GEM", 100.0);
        prices.insta.put("ROUGH_RUBY_GEM", 200.0);
        final List<GemstoneSellAdvisor.PerRough> options = GemstoneSellAdvisor.perRough("RUBY", prices, 0.01);
        assertEquals(1, options.size()); // only the best instant option
        assertEquals(198.0, options.get(0).coins(), 1e-9);
        assertEquals(Target.INSTA_SELL, options.get(0).target());
    }

    @Test
    void perfectIsNeverSoldToTheNpc() {
        final TestPrices prices = new TestPrices();
        prices.npc.put("PERFECT_RUBY_GEM", 1e9);
        assertTrue(GemstoneSellAdvisor.perRough("RUBY", prices, TAX).isEmpty());
    }

    @Test
    void noPricesMeansNoOptionsAndNoPlans() {
        final TestPrices none = new TestPrices();
        assertTrue(GemstoneSellAdvisor.perRough("RUBY", none, TAX).isEmpty());
        assertTrue(GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 1000, 10, 1), none, TAX).isEmpty());
    }

    @Test
    void zeroPriceMeansNoOrders() {
        final TestPrices prices = new TestPrices();
        prices.insta.put("ROUGH_RUBY_GEM", 0.0);
        assertTrue(GemstoneSellAdvisor.perRough("RUBY", prices, TAX).isEmpty());
    }

    @Test
    void planCraftsAsFarAsTheStockAllowsAndSellsLeftoversAtTheirOwnQuality() {
        // 1,000 Rough, 10 Flawed, 100 Fine on the bazaar sell offer: 1,000 Rough -> 12 Flawed (+40 Rough left),
        // 22 Flawed -> 0 Fine, 100 Fine -> 1 Flawless (+20 Fine left)
        final TestPrices prices = new TestPrices().ruby();
        final Plan plan = GemstoneSellAdvisor.plan(new GemstoneSackLore.Stock("RUBY", 1000, 10, 100), GemstoneTier.FLAWLESS,
                Target.SELL_OFFER, prices, TAX, OptionalDouble.empty());
        assertEquals(Map.of(GemstoneTier.FLAWLESS, 1L, GemstoneTier.FINE, 20L, GemstoneTier.FLAWED, 22L, GemstoneTier.ROUGH, 40L), plan.sold());
        final double expected = (1_916_718.0 * 1 + 22_740.0 * 20 + 484.0 * 22 + 6.27 * 40) * (1 - TAX);
        assertEquals(expected, plan.coins(), 1e-6);
    }

    @Test
    void planNeedsCraftsForAHigherGoal() {
        final TestPrices prices = new TestPrices().ruby();
        assertEquals(null, GemstoneSellAdvisor.plan(new GemstoneSackLore.Stock("RUBY", 79, 0, 0), GemstoneTier.FLAWED, Target.NPC, prices, TAX, OptionalDouble.empty()));
    }

    @Test
    void npcPlanNeverGoesToPerfect() {
        final TestPrices prices = new TestPrices().ruby();
        final List<Plan> plans = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 0, 0, 400), prices, TAX);
        assertTrue(plans.stream().noneMatch(p -> p.target() == Target.NPC && p.isPerfect()));
    }

    @Test
    void bazaarPlanBelowNpcIsHidden() {
        final TestPrices prices = new TestPrices();
        prices.npc.put("ROUGH_RUBY_GEM", 3.0);
        prices.insta.put("ROUGH_RUBY_GEM", 1.2);
        final List<Plan> plans = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 100, 0, 0), prices, TAX);
        assertEquals(1, plans.size());
        assertEquals(Target.NPC, plans.get(0).target());
    }

    @Test
    void emptySackHasNoPlans() {
        assertTrue(GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 0, 0, 0), new TestPrices().ruby(), TAX).isEmpty());
    }

    @Test
    void hintLinesAreEmptyWithoutPrices() {
        assertTrue(GemstoneSellHint.lines(new GemstoneSackLore.Stock("RUBY", 1, 1, 1), new TestPrices(), 1.25, true).isEmpty());
    }

    @Test
    void hintLinesMentionTaxAndCrystal() {
        final List<String> lines = GemstoneSellHint.lines(new GemstoneSackLore.Stock("RUBY", 1000, 10, 100), new TestPrices().ruby(), 1.125, true);
        final String text = String.join("\n", lines);
        assertTrue(text.contains("bazaar tax 1.125%"), text);
        assertTrue(text.contains("Ruby Crystal has no price: its cost is not included"), text);
        assertTrue(!text.contains("Base rate"), text);
        assertTrue(String.join("\n", GemstoneSellHint.lines(new GemstoneSackLore.Stock("RUBY", 1, 1, 1), new TestPrices().ruby(), 1.25, false))
                .contains("Base rate"));
    }

    @Test
    void planSellsStoredHigherQualitiesAsTheyAre() {
        final Plan plan = GemstoneSellAdvisor.plan(new GemstoneSackLore.Stock("RUBY", 10, 0, 3), GemstoneTier.ROUGH, Target.NPC,
                new TestPrices().ruby(), TAX, OptionalDouble.empty());
        assertEquals(Map.of(GemstoneTier.ROUGH, 10L, GemstoneTier.FINE, 3L), plan.sold());
        assertEquals(10 * 3.0 + 3 * 19_200.0, plan.coins(), 1e-9);
    }

    @Test
    void npcPlanOfEqualValuesDoesNotCraft() {
        final TestPrices prices = new TestPrices().ruby();
        prices.insta.clear();
        prices.offer.clear();
        final List<Plan> plans = GemstoneSellAdvisor.plans(new GemstoneSackLore.Stock("RUBY", 1_234_567, 5000, 1200), prices, TAX);
        assertEquals(1, plans.size());
        assertEquals(GemstoneTier.ROUGH, plans.get(0).tier());
    }

    @Test
    void wrapsLongDescriptions() {
        final List<String> lines = GemstoneSellHint.wrap("Craft to Perfect, sell 3 Perfect, 3 Flawless, 15 Fine, 32 Flawed, 7 Rough (3 crystals)", 44);
        assertTrue(lines.size() >= 2);
        assertTrue(lines.stream().allMatch(l -> l.length() <= 44));
    }

}
