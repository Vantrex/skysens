/*
 * Partly ported from SkyHelper-Networth tests/calculatorHelpers/PetNetworthHelper.test.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.calculator.Pet;
import de.vantrex.skysens.shared.networth.calculator.PetNetworthCalculator;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pet level and price rules; the first part is ported from SkyHelper-Networth's PetNetworthHelper.test.js (MIT). */
class PetTest {

    private static Map<String, Object> wolf() {
        Map<String, Object> pet = new LinkedHashMap<>();
        pet.put("type", "WOLF");
        pet.put("tier", "EPIC");
        pet.put("exp", 100000L);
        return pet;
    }

    private static Map<String, Object> with(Map<String, Object> pet, String key, Object value) {
        Map<String, Object> copy = new LinkedHashMap<>(pet);
        copy.put(key, value);
        return copy;
    }

    private static Prices prices(Map<String, Number> prices) {
        return new Prices(PriceBook.of(prices));
    }

    @Test
    void validation() {
        assertThrows(IllegalArgumentException.class, () -> new Pet(null));
        assertThrows(IllegalArgumentException.class, () -> new Pet(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Pet(Map.of("type", "WOLF")));
    }

    @Test
    void tiersAndTierBoost() {
        Pet pet = new Pet(wolf());
        assertEquals(3, pet.getTier());
        assertEquals("EPIC", pet.getTierName());
        assertEquals("EPIC", pet.getTierBoostedTierName());

        Pet boosted = new Pet(with(wolf(), "heldItem", "PET_ITEM_TIER_BOOST"));
        assertEquals(3, boosted.getTier());
        assertEquals(4, boosted.getTierBoostedTier());
        assertEquals("LEGENDARY", boosted.getTierBoostedTierName());
    }

    @Test
    void flagsAndIds() {
        assertFalse(new Pet(wolf()).isSoulbound());
        assertTrue(new Pet(with(wolf(), "type", "GRANDMA_WOLF")).isSoulbound());
        assertTrue(new Pet(with(wolf(), "skin", "SKIN")).isCosmetic());
        assertFalse(new Pet(wolf()).isCosmetic());
        assertEquals("LVL_100_EPIC_WOLF", new Pet(wolf()).getPetId(prices(Map.of("LVL_100_EPIC_WOLF", 100000))));
        assertEquals("[Lvl 35] Epic Wolf", new Pet(wolf()).petName);
        assertEquals("[Lvl 1] Legendary T-rex ✦", new Pet(Map.of("type", "TYRANNOSAURUS", "tier", "LEGENDARY",
                "exp", 0L, "skin", "X")).petName);
    }

    @Test
    void level() {
        Pet.Level level = new Pet(wolf()).level;
        assertEquals(35, level.level());
        assertEquals(100000, level.xp());
        // Past the max level the level stays at the max
        assertEquals(100, new Pet(with(wolf(), "exp", 1e12)).level.level());
        assertEquals(200, new Pet(Map.of("type", "GOLDEN_DRAGON", "tier", "LEGENDARY", "exp", 1e12)).level.level());
        // MYTHIC + tier boost = DIVINE, which has no XP curve: SkyHelper ends at the max level
        Pet divine = new Pet(Map.of("type", "X", "tier", "MYTHIC", "exp", 0L, "heldItem", "PET_ITEM_TIER_BOOST"));
        assertEquals(100, divine.level.level());
        assertEquals(0, divine.level.xpMax());
    }

    @Test
    void basePrice() {
        Pet empty = new Pet(wolf());
        empty.getBasePrice(prices(Map.of()));
        assertEquals(0, empty.basePrice);

        // Below 100: interpolated by XP between LVL_1 and LVL_100
        Pet low = new Pet(with(wolf(), "exp", 50000L));
        low.getBasePrice(prices(Map.of("LVL_1_EPIC_WOLF", 1000, "LVL_100_EPIC_WOLF", 100000)));
        assertEquals(1000 + (100000 - 1000) / 18608500.0 * 50000, low.basePrice, 1e-6);

        // 100 to 200: by level between LVL_100 and LVL_200
        Pet golden = new Pet(Map.of("type", "GOLDEN_DRAGON", "tier", "EPIC", "exp", 26353230L));
        golden.getBasePrice(prices(Map.of("LVL_100_EPIC_GOLDEN_DRAGON", 100000, "LVL_200_EPIC_GOLDEN_DRAGON", 200000)));
        assertTrue(golden.level.level() > 100 && golden.level.level() < 200);
        assertEquals(100000 + 1000.0 * (golden.level.level() - 100), golden.basePrice, 1e-6);
    }

    @Test
    void skinCountsOnlyInTheAllRun() {
        Map<String, Number> map = new HashMap<>();
        map.put("LVL_1_EPIC_WOLF", 1000);
        map.put("LVL_100_EPIC_WOLF", 100000);
        map.put("LVL_100_EPIC_WOLF_SKINNED_WHITE", 900000);
        Map<String, Object> skinned = with(with(wolf(), "exp", 1e9), "skin", "WHITE");

        Pet all = PetNetworthCalculator.calculate(new Pet(skinned), prices(map), false);
        assertEquals(900000, all.basePrice);
        Pet nonCosmetic = PetNetworthCalculator.calculate(new Pet(skinned), prices(map), true);
        assertEquals(100000, nonCosmetic.basePrice);
    }

    @Test
    void candyReducesTheValueLast() {
        Map<String, Object> pet = with(with(wolf(), "candyUsed", 2L), "heldItem", "PET_ITEM_X");
        Pet result = PetNetworthCalculator.calculate(new Pet(pet),
                prices(Map.of("LVL_1_EPIC_WOLF", 1000, "LVL_100_EPIC_WOLF", 100000, "PET_ITEM_X", 5000)), false);
        assertEquals(2, result.calculation.size());
        assertEquals("PET_ITEM", result.calculation.get(0).type());
        assertEquals("PET_CANDY", result.calculation.get(1).type());
        assertEquals(5000 - result.basePrice * 0.35, result.price, 1e-6);
    }

    @ParameterizedTest
    @CsvSource({"SPECIAL,EPIC,18608500", "VERY_SPECIAL,LEGENDARY,25353230"})
    void phoenixRarityKeepsTheFormerCurve(String tier, String formerTier, long maxXp) {
        for (double exp : new double[]{0, maxXp / 2.0, maxXp, maxXp + 1000}) {
            Pet pet = new Pet(Map.of("type", "PHOENIX", "tier", tier, "exp", exp));
            Pet former = new Pet(Map.of("type", "PHOENIX", "tier", formerTier, "exp", exp));
            assertEquals(former.level, pet.level);
            assertEquals(maxXp, pet.level.xpMax());
            assertEquals(maxXp, pet.level.xpMaxTo100());
            assertEquals(tier + "_PHOENIX", pet.basePetId);

            Map<String, Number> map = Map.of("LVL_1_" + tier + "_PHOENIX", 1000, "LVL_100_" + tier + "_PHOENIX", 100000);
            pet.getBasePrice(prices(map));
            assertEquals(exp >= maxXp ? 100000 : 1000 + (99000 * exp) / maxXp, pet.basePrice, 1e-6);
            assertEquals("LVL_100_" + tier + "_PHOENIX", pet.getPetId(prices(map)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SPECIAL", "VERY_SPECIAL"})
    void phoenixIgnoresTierBoost(String tier) {
        Pet original = new Pet(Map.of("type", "PHOENIX", "tier", tier, "exp", 100000L));
        Pet boosted = new Pet(Map.of("type", "PHOENIX", "tier", tier, "exp", 100000L, "heldItem", "PET_ITEM_TIER_BOOST"));
        assertEquals(original.getTier(), boosted.getTierBoostedTier());
        assertEquals(tier, boosted.getTierBoostedTierName());
        assertEquals(original.level, boosted.level);
    }
}
