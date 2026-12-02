package de.vantrex.skysens.client.features.mining.loot;

import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiningLootValueTest {

    /** Fixed test prices by name (per unit) and by id. */
    private static final class TestPrices implements MiningLootValue.Prices {
        final Map<String, Double> byName = new HashMap<>();
        final Map<String, Double> byId = new HashMap<>();

        @Override
        public @NotNull OptionalDouble item(@NotNull String name, int amount) {
            final Double price = this.byName.get(name);
            return price == null ? OptionalDouble.empty() : OptionalDouble.of(price * amount);
        }

        @Override
        public @NotNull OptionalDouble id(@NotNull String id) {
            final Double price = this.byId.get(id);
            return price == null ? OptionalDouble.empty() : OptionalDouble.of(price);
        }
    }

    private static RewardBlock corpse(String type) {
        return new RewardBlock(RewardBlock.Kind.CORPSE, type, null,
                List.of("Fine Peridot Gemstone x12", "Suspicious Scrap x6", "Glacite Powder x12,867"));
    }

    @Test
    void tungstenCorpseCostsItsKey() {
        final TestPrices prices = new TestPrices();
        prices.byName.put("Fine Peridot Gemstone", 10_000.0);
        prices.byName.put("Suspicious Scrap", 50_000.0);
        prices.byId.put("TUNGSTEN_KEY", 400_000.0);
        final MiningLootValue value = MiningLootValue.of(corpse("TUNGSTEN"), false, prices);
        assertEquals("TUNGSTEN_CORPSE", value.key());
        assertEquals(ProfitService.CORPSES, value.activity());
        assertEquals(420_000, value.revenue());
        assertEquals(400_000, value.cost());
        assertEquals(20_000, value.profit());
        assertTrue(value.costKnown());
        assertEquals("GLACITE:12867", value.powder());
        assertEquals(0, value.unpriced());
    }

    @Test
    void savedKeyAndLapisCostNothing() {
        final TestPrices prices = new TestPrices();
        prices.byId.put("UMBER_KEY", 300_000.0);
        assertEquals(0, MiningLootValue.of(corpse("UMBER"), true, prices).cost());
        assertEquals(0, MiningLootValue.of(corpse("LAPIS"), false, prices).cost());
        assertTrue(MiningLootValue.of(corpse("LAPIS"), false, prices).costKnown());
        assertEquals(2, MiningLootValue.of(corpse("LAPIS"), false, prices).unpriced());
    }

    @Test
    void unpricedKeyMarksCostUnknown() {
        final MiningLootValue value = MiningLootValue.of(corpse("VANGUARD"), false, new TestPrices());
        assertFalse(value.costKnown());
        assertEquals(0, value.cost());
    }

    @Test
    void nucleusCostsJungleKeyAndTheCheaperSapphire() {
        final TestPrices prices = new TestPrices();
        prices.byId.put("JUNGLE_KEY", 100_000.0);
        prices.byId.put("PRECURSOR_APPARATUS", 900_000.0);
        for (final String part : MiningLootValue.ROBOT_PARTS) {
            prices.byId.put(part, 100_000.0);
        }
        final RewardBlock block = new RewardBlock(RewardBlock.Kind.CRYSTAL_NUCLEUS, null, null, List.of("Divan Fragment"));
        final MiningLootValue parts = MiningLootValue.of(block, false, prices);
        assertEquals(700_000, parts.cost());
        assertEquals(ProfitService.CRYSTAL_NUCLEUS, parts.activity());
        prices.byId.put("PRECURSOR_APPARATUS", 500_000.0);
        assertEquals(600_000, MiningLootValue.of(block, false, prices).cost());
        prices.byId.remove("JUNGLE_KEY");
        assertFalse(MiningLootValue.of(block, false, prices).costKnown());
    }

    @Test
    void chestIsFreeWithEssence() {
        final TestPrices prices = new TestPrices();
        prices.byName.put("Rough Sapphire Gemstone", 3.0);
        prices.byId.put("ESSENCE_DIAMOND", 2_000.0);
        final RewardBlock block = new RewardBlock(RewardBlock.Kind.CHEST_LOCKPICKED, null, null,
                List.of("Rough Sapphire Gemstone x48", "Diamond Essence x2"));
        final MiningLootValue value = MiningLootValue.of(block, false, prices);
        assertEquals("CHEST_LOCKPICKED", value.key());
        assertEquals(ProfitService.MINING, value.activity());
        assertEquals(144 + 4_000, value.revenue());
        assertEquals(0, value.cost());
        assertEquals("DIAMOND:2", value.essence());
        assertEquals(4_000, value.essenceValue());
    }

    @Test
    void visitorIsNoMiningLoot() {
        assertNull(MiningLootValue.of(new RewardBlock(RewardBlock.Kind.VISITOR, "Jamie", "RARE", List.of()), false,
                new TestPrices()));
    }

}
