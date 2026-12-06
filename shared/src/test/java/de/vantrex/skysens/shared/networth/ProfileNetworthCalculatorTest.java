package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.model.CategoryValue;
import de.vantrex.skysens.shared.networth.model.ItemValue;
import de.vantrex.skysens.shared.networth.model.NetworthInput;
import de.vantrex.skysens.shared.networth.model.NetworthResult;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SkySens additions on top of SkyHelper's rules: NPC fallback, unpriced items, robustness, coins, order. */
class ProfileNetworthCalculatorTest {

    private static final ItemCatalog CATALOG = ItemCatalog.of(Map.of(
            "ROTTEN_FLESH", new CatalogItem("ROTTEN_FLESH", "Rotten Flesh", null, "COMMON", 2.0, false, null, null,
                    null, null),
            "OLD_SWORD", new CatalogItem("OLD_SWORD", "Old Sword", "SWORD", "COMMON", 10.0, false, null, null, null,
                    null)));
    private static final PriceBook PRICES = PriceBook.of(Map.of("HOT_POTATO_BOOK", 100, "LVL_1_EPIC_WOLF", 1000,
            "LVL_100_EPIC_WOLF", 100000, "ASPECT_OF_THE_END", 500000));

    private static NwItem item(String id, long count, Object... extra) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("id", id);
        for (int i = 0; i < extra.length; i += 2) {
            attributes.put((String) extra[i], extra[i + 1]);
        }
        return new NwItem(id, count, id, List.of(), attributes, id + "-identity");
    }

    private static NetworthResult run(Map<String, List<NwItem>> items, Map<String, Double> coins) {
        return new ProfileNetworthCalculator(CATALOG).calculate(new NetworthInput(items, coins), PRICES, false);
    }

    @Test
    void npcSellPriceIsTheBaseFallback() {
        NetworthResult result = run(Map.of(
                NetworthCategories.INVENTORY, List.of(item("OLD_SWORD", 1, "hot_potato_count", 2L)),
                NetworthCategories.SACKS, List.of(NwItem.basic("ROTTEN_FLESH", 100, "Rotten Flesh", null))), Map.of());

        ItemValue sword = result.categories().get(NetworthCategories.INVENTORY).items().getFirst();
        assertTrue(sword.npcPriced());
        assertEquals(10, sword.basePrice());
        assertEquals(10 + 200, sword.price(), "modifiers still count");
        assertEquals("OLD_SWORD-identity", sword.identity());

        ItemValue flesh = result.categories().get(NetworthCategories.SACKS).items().getFirst();
        assertTrue(flesh.npcPriced());
        assertEquals(200, flesh.price());
    }

    @Test
    void unpricedItemsStayWithValueZero() {
        NetworthResult result = run(Map.of(NetworthCategories.INVENTORY, List.of(
                item("ASPECT_OF_THE_END", 1), item("MYSTERY", 1),
                NwItem.basic("NO_PRICE", 3, null, null))), Map.of());

        CategoryValue inventory = result.categories().get(NetworthCategories.INVENTORY);
        assertEquals(3, inventory.items().size());
        assertEquals(2, inventory.unpricedCount());
        assertEquals("ASPECT_OF_THE_END", inventory.items().getFirst().itemId(), "sorted by price");
        assertTrue(inventory.items().get(1).unpriced());
        assertEquals(0, inventory.items().get(1).price());
        assertEquals(500000, inventory.total());
    }

    @Test
    void brokenItemsDoNotFailTheRun() {
        Map<String, Object> brokenPet = new LinkedHashMap<>();
        brokenPet.put("petInfo", "{not json");
        Map<String, Object> petWithoutType = new LinkedHashMap<>();
        petWithoutType.put("petInfo", Map.of("tier", "EPIC"));
        NetworthResult result = run(Map.of(NetworthCategories.PETS, List.of(
                new NwItem("PET", 1, "Pet", List.of(), brokenPet, "a"),
                new NwItem("PET", 1, "Pet", List.of(), petWithoutType, "b"))), Map.of());

        CategoryValue pets = result.categories().get(NetworthCategories.PETS);
        assertEquals(2, pets.unpricedCount());
        assertEquals(0, pets.total());
    }

    @Test
    void petInfoMayBeAJsonString() {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("id", "PET");
        extra.put("petInfo", "{\"type\":\"WOLF\",\"tier\":\"EPIC\",\"exp\":1.0E10,\"candyUsed\":0}");
        NetworthResult result = run(Map.of(NetworthCategories.PETS,
                List.of(new NwItem("PET", 1, "§5[Lvl 100] Wolf", List.of(), extra, null))), Map.of());

        ItemValue wolf = result.categories().get(NetworthCategories.PETS).items().getFirst();
        assertEquals("WOLF", wolf.itemId());
        assertEquals(100, wolf.petLevel());
        assertEquals(100000, wolf.price());
        assertEquals("LVL_100_EPIC_WOLF", wolf.customId());
    }

    @Test
    void soulboundPartsAndCoins() {
        Map<String, Object> rod = new LinkedHashMap<>();
        rod.put("id", "ROD");
        rod.put("hook", Map.of("part", "hook_x", "donated_museum", true));
        PriceBook prices = PriceBook.of(Map.of("ROD", 1000, "HOOK_X", 400, "ASPECT_OF_THE_END", 500000));
        NetworthResult result = new ProfileNetworthCalculator(CATALOG).calculate(new NetworthInput(
                Map.of(NetworthCategories.INVENTORY, List.of(
                        new NwItem("ROD", 1, "Rod", List.of(), rod, null),
                        new NwItem("ASPECT_OF_THE_END", 1, "AOTE", List.of("§8§l* §8Soulbound §8§l*"),
                                Map.of("id", "ASPECT_OF_THE_END"), null))),
                Map.of(NetworthCategories.PURSE, 1000.0, NetworthCategories.BANK_COOP, 5000.0)), prices, false);

        CategoryValue inventory = result.categories().get(NetworthCategories.INVENTORY);
        assertEquals(1400 + 500000, inventory.total());
        assertEquals(400 + 500000, inventory.soulboundTotal());
        assertEquals(1000, result.categories().get(NetworthCategories.PURSE).total());
        assertEquals(1400 + 500000 + 6000, result.total());
        assertEquals(1000 + 6000, result.unsoulboundTotal());

        ItemValue rodValue = inventory.items().get(1);
        assertFalse(rodValue.soulbound());
        assertEquals(400, rodValue.soulboundValue());
    }

    @Test
    void categoriesInDisplayOrder() {
        NetworthResult result = run(new LinkedHashMap<>(Map.of(
                "CUSTOM", List.of(),
                NetworthCategories.SACKS, List.of(),
                NetworthCategories.INVENTORY, List.of())), Map.of(NetworthCategories.PURSE, 1.0));
        assertEquals(List.of(NetworthCategories.PURSE, NetworthCategories.INVENTORY, NetworthCategories.SACKS, "CUSTOM"),
                List.copyOf(result.categories().keySet()));
    }

    @Test
    void cosmeticItemsLeaveTheNonCosmeticRun() {
        PriceBook prices = PriceBook.of(Map.of("DYE_X", 1000, "RUNE_MUSIC_1", 50));
        NetworthInput input = new NetworthInput(Map.of(NetworthCategories.INVENTORY, List.of(
                new NwItem("DYE_X", 1, "X Dye", List.of(), Map.of("id", "DYE_X"), null),
                NwItem.basic("RUNE_MUSIC_1", 2, null, null))), Map.of());
        ProfileNetworthCalculator calculator = new ProfileNetworthCalculator(ItemCatalog.EMPTY);

        assertEquals(1100, calculator.calculate(input, prices, false).total());
        NetworthResult nonCosmetic = calculator.calculate(input, prices, true);
        assertTrue(nonCosmetic.nonCosmetic());
        assertEquals(0, nonCosmetic.total());
        assertTrue(nonCosmetic.categories().get(NetworthCategories.INVENTORY).items().isEmpty());
    }
}
