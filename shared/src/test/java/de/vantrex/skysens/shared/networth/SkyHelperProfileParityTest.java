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
import de.vantrex.skysens.shared.networth.util.Js;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A hand-made profile (fixed prices and item data, {@code skyhelper-profile.json}) valued by the Java port and by
 * SkyHelper-Networth's own {@code ProfileNetworthCalculator} (expected values recorded once from their code): every
 * category total, soulbound part and priced item must match, in both runs. Covers stars, master stars, gemstones,
 * scrolls, enchantments with upgrades, potato books, recombobulator, reforge, art of war, skins, dyes, runes, soulbound
 * items, museum items, rod parts, enchanted books, prestige, Midas, Pickonimbus, Avarice, enrichment, the unique
 * modifier dedupe, pets (level 1-100, 100-200, held item, skin, soulbound pet skin, candy, petInfo as JSON string),
 * sacks, essence and coins.
 */
class SkyHelperProfileParityTest {

    private static final double TOLERANCE = 1e-9;
    private static final Map<String, String> CATEGORIES = Map.of(
            "inventory", NetworthCategories.INVENTORY,
            "accessories", NetworthCategories.ACCESSORIES,
            "pets", NetworthCategories.PETS,
            "sacks", NetworthCategories.SACKS,
            "essence", NetworthCategories.ESSENCE);
    private static final Set<String> UNPRICED_IN_FIXTURE = Set.of("UNPRICED_THING", "NO_PRICE_ITEM");

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void matchesSkyHelper(boolean nonCosmetic) {
        Map<String, Object> fixture = Fixtures.resource("/networth/skyhelper-profile.json");
        Map<String, Object> input = Js.map(fixture.get("input"));
        Map<String, Object> expected = Js.map(Js.map(fixture.get("expected")).get(nonCosmetic ? "nonCosmetic" : "all"));

        NetworthResult result = new ProfileNetworthCalculator(catalog(input))
                .calculate(networthInput(input), PriceBook.of(prices(input)), nonCosmetic);

        assertClose(Js.num(expected.get("networth")), result.total(), "networth");
        assertClose(Js.num(expected.get("unsoulboundNetworth")), result.unsoulboundTotal(), "unsoulbound networth");

        Map<String, Object> types = Js.map(expected.get("types"));
        for (Map.Entry<String, Object> type : types.entrySet()) {
            Map<String, Object> want = Js.map(type.getValue());
            CategoryValue got = result.categories().get(CATEGORIES.get(type.getKey()));
            double total = Js.num(want.get("total"));
            assertClose(total, got.total(), type.getKey() + " total");
            assertClose(total - Js.num(want.get("unsoulboundTotal")), got.soulboundTotal(), type.getKey() + " soulbound");
            assertItems(type.getKey(), Js.list(want.get("items")), got.items());
        }
    }

    private static void assertItems(String category, List<Object> expectedItems, List<ItemValue> actualItems) {
        Comparator<String[]> order = Comparator.comparing((String[] key) -> key[0]).thenComparing(key -> key[1]);
        List<Map<String, Object>> want = new ArrayList<>();
        expectedItems.forEach(item -> want.add(Js.map(item)));
        want.sort(Comparator.comparing(item -> new String[]{Js.str(item.get("name")), price(Js.num(item.get("price")))},
                order));

        List<ItemValue> priced = new ArrayList<>();
        for (ItemValue item : actualItems) {
            if (item.unpriced()) {
                assertTrue(UNPRICED_IN_FIXTURE.contains(item.itemId()), category + ": unexpected unpriced " + item);
                assertEquals(0, item.price());
            } else {
                priced.add(item);
            }
        }
        priced.sort(Comparator.comparing(item -> new String[]{item.name(), price(item.price())}, order));

        assertEquals(want.stream().map(item -> Js.str(item.get("name"))).collect(Collectors.toList()),
                priced.stream().map(ItemValue::name).collect(Collectors.toList()), category + " items");
        for (int i = 0; i < want.size(); i++) {
            Map<String, Object> w = want.get(i);
            ItemValue got = priced.get(i);
            String where = category + " " + got.name();
            assertEquals(Js.str(w.get("id")), got.itemId(), where + " id");
            if (w.get("customId") != null) {
                assertEquals(Js.str(w.get("customId")), got.customId(), where + " customId");
            }
            assertClose(Js.num(w.get("price")), got.price(), where + " price");
            if (w.get("basePrice") != null) {
                assertClose(Js.num(w.get("basePrice")), got.basePrice(), where + " base price");
            }
            assertClose(Js.num(w.get("soulboundPortion")), got.soulboundPortion(), where + " soulbound portion");
            assertEquals(Js.truthy(w.get("soulbound")), got.soulbound(), where + " soulbound");
            assertEquals(Js.truthy(w.get("cosmetic")), got.cosmetic(), where + " cosmetic");
            assertEquals((long) Js.num(w.get("count")), got.count(), where + " count");
        }
    }

    private static String price(double price) {
        return String.format("%030.6f", price);
    }

    static NetworthInput networthInput(Map<String, Object> input) {
        Map<String, List<NwItem>> items = new LinkedHashMap<>();
        for (Map.Entry<String, Object> category : Js.map(input.get("items")).entrySet()) {
            List<NwItem> list = new ArrayList<>();
            for (Object entry : Js.list(category.getValue())) {
                list.add(nwItem(category.getKey(), Js.map(entry)));
            }
            items.put(CATEGORIES.get(category.getKey()), list);
        }
        Map<String, Object> coins = Js.map(input.get("coins"));
        Map<String, Double> coinCategories = new LinkedHashMap<>();
        coinCategories.put(NetworthCategories.PURSE, Js.num(coins.get("purse")));
        coinCategories.put(NetworthCategories.BANK_COOP, Js.num(coins.get("bank")));
        coinCategories.put(NetworthCategories.BANK_PERSONAL, Js.num(coins.get("personalBank")));
        return new NetworthInput(items, coinCategories);
    }

    /** SkyHelper's input shapes to the neutral model: pet data, id + amount, or an item with its NBT. */
    private static NwItem nwItem(String category, Map<String, Object> entry) {
        if (category.equals("pets")) {
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("petInfo", entry);
            return new NwItem("PET", 1, null, List.of(), extra, null);
        }
        if (entry.containsKey("amount")) {
            return NwItem.basic(Js.str(entry.get("id")), (long) Js.num(entry.get("amount")), null, null);
        }
        Map<String, Object> tag = Js.map(entry.get("tag"));
        Map<String, Object> display = Js.map(tag.get("display"));
        Map<String, Object> extra = Js.map(tag.get("ExtraAttributes"));
        List<String> lore = new ArrayList<>();
        Js.list(display.get("Lore")).forEach(line -> lore.add(Js.str(line)));
        return new NwItem(Js.str(extra.get("id")), (long) Js.num(entry.get("Count")), Js.str(display.get("Name")), lore,
                extra, null);
    }

    static ItemCatalog catalog(Map<String, Object> input) {
        Map<String, CatalogItem> items = new HashMap<>();
        for (Object entry : Js.list(input.get("catalog"))) {
            Map<String, Object> json = Js.map(entry);
            String id = Js.str(json.get("id"));
            items.put(id, Fixtures.catalogItem(id, json));
        }
        return ItemCatalog.of(items);
    }

    static Map<String, Number> prices(Map<String, Object> input) {
        Map<String, Number> prices = new HashMap<>();
        Js.map(input.get("prices")).forEach((id, price) -> prices.put(id, Js.num(price)));
        return prices;
    }

    private static void assertClose(double expected, double actual, String what) {
        assertEquals(expected, actual, Math.max(TOLERANCE, Math.abs(expected) * TOLERANCE), what);
    }
}
