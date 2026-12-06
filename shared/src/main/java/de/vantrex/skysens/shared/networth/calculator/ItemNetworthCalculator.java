package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.model.ItemValue;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import de.vantrex.skysens.shared.networth.util.Js;
import de.vantrex.skysens.shared.networth.util.Json;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Values one {@link NwItem}: picks the calculator by the item's shape (pet, basic, SkyBlock item, see {@link NwItem}),
 * then applies the SkySens additions on top of SkyHelper's rules:
 * <ul>
 *     <li>NPC fallback: if nothing priced the item's base, the catalog's NPC sell price x count is the base
 *     ({@code npcPriced}).</li>
 *     <li>Unpriced items are kept with value 0 and {@code unpriced} (SkyHelper drops them).</li>
 *     <li>An item that can't be valued (broken pet data, an unexpected attribute shape) is kept as unpriced instead
 *     of failing the whole run.</li>
 * </ul>
 */
public final class ItemNetworthCalculator {

    private final ItemCatalog catalog;

    public ItemNetworthCalculator(ItemCatalog catalog) {
        this.catalog = catalog;
    }

    /** Values one item with its own price cache. Empty if the item doesn't count in this run. */
    public Optional<ItemValue> calculate(String category, NwItem item, PriceBook prices, boolean nonCosmetic) {
        return calculate(category, item, new Prices(prices), nonCosmetic);
    }

    /** Values one item. Empty if the item doesn't count in this run (cosmetic in the non-cosmetic run, amount 0). */
    public Optional<ItemValue> calculate(String category, NwItem item, Prices prices, boolean nonCosmetic) {
        try {
            Object petInfo = item.extra().get("petInfo");
            if (petInfo != null) {
                return Optional.of(pet(category, item, petInfo, prices, nonCosmetic));
            }
            if (item.extra().isEmpty()) {
                return basic(category, item, prices, nonCosmetic);
            }
            return skyBlockItem(category, item, prices, nonCosmetic);
        } catch (RuntimeException e) {
            return Optional.of(unpriced(category, item));
        }
    }

    private ItemValue pet(String category, NwItem item, Object petInfo, Prices prices, boolean nonCosmetic) {
        Map<String, Object> petData = petInfo instanceof String json ? Js.map(Json.parse(json)) : Js.map(petInfo);
        Pet pet = PetNetworthCalculator.calculate(new Pet(petData), prices, nonCosmetic);
        double price = pet.price + pet.basePrice;
        return new ItemValue(category, item.identity(), pet.type, pet.getPetId(prices), pet.petName, 1, price,
                pet.basePrice, 0, pet.calculation, pet.isSoulbound(), pet.isCosmetic(), false, !Js.truthy(price),
                pet.level.level(), item);
    }

    private Optional<ItemValue> basic(String category, NwItem item, Prices prices, boolean nonCosmetic) {
        String id = item.itemId();
        if (id == null || !BasicItemNetworthCalculator.counts(id, item.count(), nonCosmetic)) {
            return Optional.empty();
        }
        CatalogItem catalogItem = catalog.find(id).orElse(CatalogItem.UNKNOWN);
        double price = BasicItemNetworthCalculator.price(id, item.count(), prices);
        boolean npcPriced = false;
        if (!Js.truthy(price)) {
            double npc = npcPrice(catalogItem);
            if (npc > 0) {
                price = npc * item.count();
                npcPriced = true;
            }
        }
        String name = BasicItemNetworthCalculator.name(id, catalogItem, item.name());
        return Optional.of(new ItemValue(category, item.identity(), id, id, name, item.count(), price, price, 0,
                List.of(), false, false, npcPriced, !Js.truthy(price), null, item));
    }

    private Optional<ItemValue> skyBlockItem(String category, NwItem item, Prices prices, boolean nonCosmetic) {
        Optional<SkyBlockItem> calculated = SkyBlockItemNetworthCalculator.calculate(new SkyBlockItem(item, catalog),
                prices, nonCosmetic);
        if (calculated.isEmpty()) {
            return Optional.empty();
        }
        SkyBlockItem result = calculated.get();

        boolean npcPriced = false;
        if (!Js.truthy(result.basePrice)) {
            double npc = npcPrice(result.skyblockItem);
            if (npc > 0) {
                result.basePrice = npc * result.count;
                npcPriced = true;
            }
        }

        double price = result.price + result.basePrice;
        return Optional.of(new ItemValue(category, item.identity(), result.baseItemId, result.itemId, result.itemName,
                result.count, price, result.basePrice, result.soulboundPortion, result.calculation,
                result.isSoulbound(), result.isCosmetic(), npcPriced, !Js.truthy(price), null, item));
    }

    private static double npcPrice(CatalogItem catalogItem) {
        Double npc = catalogItem.npcSellPrice();
        return npc != null && npc > 0 && Double.isFinite(npc) ? npc : 0;
    }

    /** An item that can't be valued: value 0, unpriced. */
    private ItemValue unpriced(String category, NwItem item) {
        String id = item.resolvedId();
        String name = item.name() != null ? Js.stripFormatting(item.name()) : Js.titleCase(id);
        return new ItemValue(category, item.identity(), id, id, name, item.count(), 0, 0, 0, List.<Calculation>of(),
                false, false, false, true, null, item);
    }
}
