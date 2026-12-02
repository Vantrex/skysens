package de.vantrex.skysens.client.features.mining.fossil;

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

/** The loot lines follow SkyHanni's regexes (EXCAVATION COMPLETE block), not captured in the user's logs yet. */
class FossilExcavationValueTest {

    private static final class TestPrices implements FossilExcavationValue.Prices {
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

    private static RewardBlock block(String... lines) {
        return new RewardBlock(RewardBlock.Kind.EXCAVATION, null, null, List.of(lines));
    }

    @Test
    void valuesLootDustAndScrap() {
        final TestPrices prices = new TestPrices();
        prices.byId.put("SUSPICIOUS_SCRAP", 200_000.0);
        prices.byId.put("ESSENCE_GOLD", 10_000.0);
        prices.byName.put("Flawed Aquamarine Gemstone", 100.0);
        prices.byName.put("Tusk Fossil", 400_000.0);
        final FossilExcavationValue v = FossilExcavationValue.of(block("Flawed Aquamarine Gemstone x40", "Tusk Fossil",
                "Gold Essence x20", "Fossil Dust x30", "Glacite Powder x3,000", "Mystery Item"), prices);
        // 4,000 + 400,000 + 200,000 (essence) + 30 dust * 400 = 12,000
        assertEquals(616_000, v.revenue());
        assertEquals(200_000, v.cost());
        assertEquals(416_000, v.profit());
        assertTrue(v.costKnown());
        assertEquals(30, v.dust());
        assertEquals("GLACITE:3000", v.powder());
        assertEquals(1, v.unpriced());
        assertFalse(v.empty());
        assertEquals("Flawed Aquamarine Gemstone:40,Tusk Fossil:1,GOLD Essence:20,Fossil Dust:30,GLACITE Powder:3000,"
                + "Mystery Item:1", v.loot());
    }

    @Test
    void dustLineWithCountFirst() {
        final TestPrices prices = new TestPrices();
        prices.byId.put("SUSPICIOUS_SCRAP", 500_000.0);
        final FossilExcavationValue v = FossilExcavationValue.of(block("+20 Fossil Dust"), prices);
        assertEquals(20, v.dust());
        assertEquals(20_000, v.revenue());
    }

    @Test
    void emptyExcavationLosesTheScrap() {
        final TestPrices prices = new TestPrices();
        prices.byId.put("SUSPICIOUS_SCRAP", 150_000.0);
        final FossilExcavationValue v = FossilExcavationValue.nothing(prices);
        assertTrue(v.empty());
        assertEquals(-150_000, v.profit());
        assertEquals("", v.loot());
        assertNull(v.powder());
    }

    @Test
    void scrapWithoutPriceIsUnknownCost() {
        final FossilExcavationValue v = FossilExcavationValue.nothing(new TestPrices());
        assertFalse(v.costKnown());
        assertEquals(0, v.cost());
    }

    @Test
    void lootIsCutAtTheAttributeLimit() {
        final String[] lines = new String[30];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = "Some Very Long Item Name Number " + i + " x2";
        }
        final FossilExcavationValue v = FossilExcavationValue.of(block(lines), new TestPrices());
        assertEquals(FossilExcavationValue.MAX_LOOT_LENGTH, v.loot().length());
    }
}
