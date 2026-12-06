package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.calculator.Handlers;
import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Pet;
import de.vantrex.skysens.shared.networth.calculator.PetHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import de.vantrex.skysens.shared.networth.util.Js;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Replays SkyHelper-Networth's own handler test tables ({@code tests/handlers/*.test.js}, all 40 handlers) against the
 * Java port, with the same assertions as their {@code BaseHandlerTest}: whether the handler applies, the calculation
 * lines, the price change, the new base price and the soulbound portion change. The fixture is generated from their
 * test files (expected values are their evaluated expressions), see {@code skyhelper-handler-cases.json}.
 */
class SkyHelperHandlerCasesTest {

    private static final double TOLERANCE = 1e-9;

    @TestFactory
    Stream<DynamicContainer> skyHelperHandlerCases() {
        Map<String, Object> cases = Js.map(Fixtures.resource("/networth/skyhelper-handler-cases.json").get("cases"));
        assertEquals(40, cases.size(), "all 40 SkyHelper handlers have cases");
        return cases.entrySet().stream().map(handlerCases -> DynamicContainer.dynamicContainer(handlerCases.getKey(),
                Js.list(handlerCases.getValue()).stream().map(c -> {
                    Map<String, Object> testCase = Js.map(c);
                    return DynamicTest.dynamicTest(Js.str(testCase.get("description")),
                            () -> run(handlerCases.getKey(), testCase));
                })));
    }

    private static void run(String handlerName, Map<String, Object> testCase) {
        Map<String, Object> item = Js.map(testCase.get("item"));
        Map<String, Object> priceMap = Js.map(testCase.get("prices"));
        Prices prices = new Prices(priceMap == null ? PriceBook.EMPTY : PriceBook.of(numbers(priceMap)));
        boolean shouldApply = Js.truthy(testCase.get("shouldApply"));

        ItemHandler itemHandler = itemHandler(handlerName);
        if (itemHandler != null) {
            SkyBlockItem state = skyBlockItem(item, Js.map(testCase.get("catalog")));
            double priceBefore = state.price;
            double soulboundBefore = state.soulboundPortion;
            assertEquals(shouldApply, itemHandler.applies(state), "applies()");
            if (shouldApply) {
                itemHandler.calculate(state, prices);
            }
            assertCalculation(Js.list(testCase.get("expectedCalculation")), state.calculation);
            if (testCase.containsKey("expectedNewBasePrice")) {
                assertClose(Js.num(testCase.get("expectedNewBasePrice")), state.basePrice, "base price");
            }
            if (testCase.containsKey("expectedSoulboundPortionChange")) {
                assertClose(Js.num(testCase.get("expectedSoulboundPortionChange")),
                        state.soulboundPortion - soulboundBefore, "soulbound portion change");
            }
            assertClose(expectedPriceChange(testCase), state.price - priceBefore, "price change");
            return;
        }

        PetHandler petHandler = petHandler(handlerName);
        assertNotNull(petHandler, "no handler " + handlerName);
        Pet pet = pet(item);
        double priceBefore = pet.price;
        assertEquals(shouldApply, petHandler.applies(pet), "applies()");
        if (shouldApply) {
            petHandler.calculate(pet, prices);
        }
        assertCalculation(Js.list(testCase.get("expectedCalculation")), pet.calculation);
        if (testCase.containsKey("expectedNewBasePrice")) {
            assertClose(Js.num(testCase.get("expectedNewBasePrice")), pet.basePrice, "base price");
        }
        assertClose(expectedPriceChange(testCase), pet.price - priceBefore, "price change");
    }

    private static double expectedPriceChange(Map<String, Object> testCase) {
        return testCase.containsKey("expectedPriceChange") ? Js.num(testCase.get("expectedPriceChange")) : 0;
    }

    /** The handler's working item, built like SkyHelper's mock: a real item plus the mock's overrides. */
    private static SkyBlockItem skyBlockItem(Map<String, Object> mock, Map<String, Object> lookups) {
        String itemId = mock.get("itemId") == null ? null : Js.str(mock.get("itemId"));
        String baseItemId = mock.get("baseItemId") != null ? Js.str(mock.get("baseItemId"))
                : itemId != null ? itemId : "TEST_ITEM";

        Map<String, CatalogItem> catalog = new HashMap<>();
        if (lookups != null) {
            lookups.forEach((id, json) -> catalog.put(id, Fixtures.catalogItem(id, Js.map(json))));
        }
        Map<String, Object> skyblockItem = Js.map(mock.get("skyblockItem"));
        if (skyblockItem != null && !skyblockItem.isEmpty()) {
            catalog.put(baseItemId, Fixtures.catalogItem(baseItemId, skyblockItem));
        }

        Map<String, Object> extra = Js.map(mock.get("extraAttributes"));
        List<Object> lore = Js.list(mock.get("itemLore"));
        List<String> loreLines = new ArrayList<>();
        if (lore != null) {
            lore.forEach(line -> loreLines.add(Js.str(line)));
        }
        long count = mock.get("count") == null ? 1 : (long) Js.num(mock.get("count"));
        String name = mock.get("itemName") == null ? "" : Js.str(mock.get("itemName"));
        NwItem nwItem = new NwItem(baseItemId, count, name, loreLines,
                extra == null ? new LinkedHashMap<>() : extra, null);

        SkyBlockItem state = new SkyBlockItem(nwItem, ItemCatalog.of(catalog));
        state.itemId = itemId;
        state.nonCosmetic = Js.truthy(mock.get("nonCosmetic"));
        state.price = Js.numOrZero(mock.get("price"));
        state.basePrice = Js.numOrZero(mock.get("basePrice"));
        state.soulboundPortion = Js.numOrZero(mock.get("soulboundPortion"));
        return state;
    }

    /** The pet's working state: SkyHelper's mocks often carry only the fields a handler reads. */
    private static Pet pet(Map<String, Object> mock) {
        Map<String, Object> petData = new LinkedHashMap<>();
        Map<String, Object> mockData = Js.map(mock.get("petData"));
        if (mockData != null) {
            petData.putAll(mockData);
        }
        petData.putIfAbsent("type", "TEST_PET");
        petData.putIfAbsent("tier", "COMMON");
        if (petData.get("exp") == null) {
            petData.put("exp", 0L);
        }
        Pet pet = new Pet(petData);
        if (mockData == null || !mockData.containsKey("exp")) {
            petData.remove("exp");
        }

        Map<String, Object> level = Js.map(mock.get("level"));
        if (level != null) {
            pet.level = new Pet.Level(
                    level.get("level") == null ? 1 : (int) Js.num(level.get("level")),
                    Js.numOrZero(level.get("xpMax")),
                    level.get("xpMaxTo100") == null ? Double.NaN : Js.num(level.get("xpMaxTo100")),
                    Js.numOrZero(level.get("xp")));
        }
        if (mock.containsKey("skin")) {
            pet.skin = Js.truthy(mock.get("skin")) ? Js.str(mock.get("skin")) : null;
        }
        pet.nonCosmetic = Js.truthy(mock.get("nonCosmetic"));
        pet.price = Js.numOrZero(mock.get("price"));
        pet.basePrice = Js.numOrZero(mock.get("basePrice"));
        return pet;
    }

    private static void assertCalculation(List<Object> expected, List<Calculation> actual) {
        List<Object> lines = expected == null ? List.of() : expected;
        if (lines.size() != actual.size()) {
            fail("calculation lines: expected " + lines + " but was " + actual);
        }
        for (int i = 0; i < lines.size(); i++) {
            Map<String, Object> want = Js.map(lines.get(i));
            Calculation got = actual.get(i);
            String where = "line " + i + " " + got;
            assertEquals(Js.str(want.get("id")), got.id(), where + " id");
            assertEquals(Js.str(want.get("type")), got.type(), where + " type");
            assertClose(Js.num(want.get("price")), got.price(), where + " price");
            assertClose(Js.num(want.get("count")), got.count(), where + " count");
            Integer star = want.get("star") == null ? null : (int) Js.num(want.get("star"));
            assertEquals(star, got.star(), where + " star");
            assertEquals(Js.truthy(want.get("soulbound")), got.soulbound(), where + " soulbound");
        }
    }

    private static void assertClose(double expected, double actual, String what) {
        if (Double.isNaN(expected) && Double.isNaN(actual)) {
            return;
        }
        double tolerance = Math.max(TOLERANCE, Math.abs(expected) * TOLERANCE);
        assertEquals(expected, actual, tolerance, what);
    }

    private static Map<String, Number> numbers(Map<String, Object> prices) {
        Map<String, Number> out = new HashMap<>();
        prices.forEach((id, price) -> {
            if (price != null) {
                out.put(id, Js.num(price));
            }
        });
        return out;
    }

    private static ItemHandler itemHandler(String name) {
        return Handlers.ITEM_HANDLERS.stream()
                .filter(h -> h.getClass().getSimpleName().equals(name + "Handler")).findFirst().orElse(null);
    }

    private static PetHandler petHandler(String name) {
        return Handlers.PET_HANDLERS.stream()
                .filter(h -> h.getClass().getSimpleName().equals(name + "Handler")).findFirst().orElse(null);
    }
}
