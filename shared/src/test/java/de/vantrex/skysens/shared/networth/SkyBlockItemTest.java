/*
 * Partly ported from SkyHelper-Networth tests/calculatorHelpers/SkyBlockItemNetworthHelper.test.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ported from SkyHelper-Networth tests/calculatorHelpers/SkyBlockItemNetworthHelper.test.js (MIT). */
class SkyBlockItemTest {

    /** Like their mock: every id is known, tier COMMON, COSMETIC if the id says so. */
    private static final ItemCatalog CATALOG = id -> Optional.of(new CatalogItem(id, null,
            id.contains("COSMETIC") ? "COSMETIC" : "WEAPON", "COMMON", null, false, null, null, null, null));

    private static SkyBlockItem withLore(String name, List<String> lore, long count, Object... extra) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        for (int i = 0; i < extra.length; i += 2) {
            attributes.put((String) extra[i], extra[i + 1]);
        }
        return new SkyBlockItem(new NwItem(null, count, name, lore, attributes, null), CATALOG);
    }

    private static SkyBlockItem item(String name, Object... extra) {
        return withLore(name, List.of("Test Lore"), 1, extra);
    }

    private static Prices prices(Object... entries) {
        Map<String, Number> map = new LinkedHashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            map.put((String) entries[i], (Number) entries[i + 1]);
        }
        return new Prices(PriceBook.of(map));
    }

    @Test
    void constructorStripsFormatting() {
        SkyBlockItem helper = item("§6Test Item", "id", "TEST_ITEM");
        assertEquals("Test Item", helper.itemName);
        assertEquals("TEST_ITEM", helper.itemId);
    }

    @Test
    void skinnedItemsUseTheSkinnedPriceOnlyIfHigher() {
        assertEquals("TEST_ITEM_SKINNED_NEW_SKIN", item("Test", "id", "TEST_ITEM", "skin", "NEW_SKIN")
                .getItemId(prices("TEST_ITEM", 100, "TEST_ITEM_SKINNED_NEW_SKIN", 200)));
        assertEquals("TEST_ITEM", item("Test", "id", "TEST_ITEM", "skin", "NEW_SKIN")
                .getItemId(prices("TEST_ITEM", 100)));
        // No base price: SkyHelper's comparison against undefined is false
        assertEquals("TEST_ITEM", item("Test", "id", "TEST_ITEM", "skin", "NEW_SKIN")
                .getItemId(prices("TEST_ITEM_SKINNED_NEW_SKIN", 200)));
    }

    @Test
    void specialIds() {
        assertEquals("RUNE_BLOOD_3", item("Rune", "id", "RUNE", "runes", Map.of("BLOOD", 3L)).getItemId(prices()));
        assertEquals("RUNE_MUSIC_3", item("Rune", "id", "UNIQUE_RUNE", "runes", Map.of("MUSIC", 3L)).getItemId(prices()));
        assertEquals("PARTY_HAT_SLOTH_COOL", item("Sloth Hat", "id", "PARTY_HAT_SLOTH", "party_hat_emoji", "cool")
                .getItemId(prices("PARTY_HAT_SLOTH_COOL", 1000)));
        assertEquals("NEW_YEAR_CAKE_2024", item("Cake", "id", "NEW_YEAR_CAKE", "new_years_cake", 2024L)
                .getItemId(prices()));
        assertEquals("PARTY_HAT_CRAB_RED", item("Crab Hat", "id", "PARTY_HAT_CRAB", "party_hat_color", "red")
                .getItemId(prices()));
        assertEquals("BALLOON_HAT_2024_BLUE", item("Balloon", "id", "BALLOON_HAT_2024", "party_hat_color", "blue")
                .getItemId(prices()));
        assertEquals("DCTR_SPACE_HELM_EDITIONED", item("Space Helmet", "id", "DCTR_SPACE_HELM", "edition", 1L)
                .getItemId(prices()));
        assertEquals("CREATIVE_MIND_UNEDITIONED", item("Creative Mind", "id", "CREATIVE_MIND").getItemId(prices()));
        assertEquals("ANCIENT_ELEVATOR_EDITIONED", item("Elevator", "id", "ANCIENT_ELEVATOR", "edition", 1L)
                .getItemId(prices()));
        assertEquals("TEST_ITEM_SHINY", item("Shiny", "id", "TEST_ITEM", "is_shiny", true)
                .getItemId(prices("TEST_ITEM_SHINY", 1000)));
        assertEquals("TEST_ITEM", item("Fragged", "id", "STARRED_TEST_ITEM").getItemId(prices("TEST_ITEM", 1000)));
        assertEquals("NORMAL_ITEM", item("Regular", "id", "NORMAL_ITEM").getItemId(prices()));
    }

    @Test
    void itemNames() {
        assertEquals("Beastmaster Crest (Common)", item("Beastmaster Crest", "id", "BEASTMASTER_CREST").getItemName());
        assertEquals("Test Exp Boost (Boost)", item("Test Exp Boost", "id", "TEST_EXP_BOOST").getItemName());
        assertEquals("Regular Item", item("Regular Item", "id", "NORMAL_ITEM").getItemName());
    }

    @Test
    void flags() {
        assertTrue(item("Rune", "id", "RUNE", "runes", Map.of("BLOOD", 3L)).isRune());
        assertTrue(item("Thing", "id", "COSMETIC_ITEM").isCosmetic());
        assertTrue(withLore("Thing", List.of("§5§lEPIC COSMETIC"), 1, "id", "HAT").isCosmetic(), "last lore line");
        assertTrue(item("Dirt", "id", "BEDROCK").isCosmetic(), "SkyHelper's NON_COSMETIC_ITEMS count as cosmetic");
        assertFalse(item("Sword", "id", "ASPECT_OF_THE_END").isCosmetic());

        assertTrue(withLore("Staff", List.of("§8§l* §8Soulbound §8§l*"), 1, "id", "X").isSoulbound());
        assertTrue(withLore("Staff", List.of("§8§l* §8Co-op Soulbound §8§l*"), 1, "id", "X").isSoulbound());
        assertTrue(withLore("Staff", List.of("* Soulbound *"), 1, "id", "X").isSoulbound(), "lore without formatting");
        assertTrue(item("Dagger", "id", "X", "donated_museum", 1L).isSoulbound());
        assertFalse(item("Dagger", "id", "X").isSoulbound());

        assertTrue(item("Ring", "id", "X", "rarity_upgrades", 1L).isRecombobulated());
        assertFalse(item("Ring", "id", "X", "rarity_upgrades", 1L, "item_tier", 3L).isRecombobulated());
    }

    @Test
    void basePriceTimesCount() {
        SkyBlockItem single = withLore("Test", List.of(), 1, "id", "TEST_ITEM");
        single.getBasePrice(prices("TEST_ITEM", 1000));
        assertEquals(1000, single.basePrice);

        SkyBlockItem stack = withLore("Test", List.of(), 5, "id", "TEST_ITEM");
        stack.getBasePrice(prices("TEST_ITEM", 1000));
        assertEquals(5000, stack.basePrice);
    }
}
