/*
 * Ported from SkyHelper-Networth calculators/ProfileNetworthCalculator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.model.CategoryValue;
import de.vantrex.skysens.shared.networth.model.ItemValue;
import de.vantrex.skysens.shared.networth.model.NetworthInput;
import de.vantrex.skysens.shared.networth.model.NetworthResult;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Values a whole profile: every item per category, coins per category, and the totals. One call is one run (one price
 * book, all or non-cosmetic); a reading runs it four times (buy order / insta buy x all / non-cosmetic).
 *
 * <p>Differences to SkyHelper's {@code ProfileNetworthCalculator}, on purpose:
 * <ul>
 *     <li>Items are not stacked by id and price: the caller tracks every item by its identity.</li>
 *     <li>Unpriced items stay in the list with value 0 (see {@link ItemNetworthCalculator}).</li>
 *     <li>No parsing of the Hypixel profile API: the input is what the mod read from menus. Duplicates across
 *     containers are removed by the caller.</li>
 * </ul>
 * Kept: per-category totals and soulbound totals, purse and banks as coins, and the profile-wide dedupe of modifiers
 * of items whose copies share modifiers ({@code SAFARI_BELT}).
 *
 * <p>Stateless and thread-safe; {@link #calculate} may run on any thread.
 */
public final class ProfileNetworthCalculator {

    private static final Comparator<ItemValue> BY_PRICE_DESC = Comparator.comparingDouble(ItemValue::price).reversed();

    private final ItemNetworthCalculator itemCalculator;

    public ProfileNetworthCalculator(ItemCatalog catalog) {
        this.itemCalculator = new ItemNetworthCalculator(catalog);
    }

    /** One run over the profile. */
    public NetworthResult calculate(NetworthInput input, PriceBook priceBook, boolean nonCosmetic) {
        Prices prices = new Prices(priceBook);
        Map<String, Set<String>> countedModifiers = new HashMap<>();
        Map<String, CategoryValue> categories = new LinkedHashMap<>();
        double total = 0;
        double soulboundTotal = 0;

        for (String category : categoryOrder(input)) {
            List<ItemValue> items = new ArrayList<>();
            for (NwItem item : input.items().getOrDefault(category, List.of())) {
                if (item == null) {
                    continue;
                }
                Optional<ItemValue> value = itemCalculator.calculate(category, item, prices, nonCosmetic);
                value.ifPresent(items::add);
            }

            // Some combined items remain as separate records across containers: count each modifier once per profile
            for (int i = 0; i < items.size(); i++) {
                ItemValue item = items.get(i);
                if (Js.truthy(item.price()) && Js.in(MiscConstants.ITEMS_WITH_UNIQUE_MODIFIERS, item.itemId())) {
                    items.set(i, dedupeModifiers(item, countedModifiers.computeIfAbsent(item.itemId(),
                            id -> new HashSet<>())));
                }
            }

            items.sort(BY_PRICE_DESC);
            Double coins = input.coins().get(category);
            double categoryTotal = coins == null ? 0 : finite(coins);
            double categorySoulbound = 0;
            int unpriced = 0;
            for (ItemValue item : items) {
                categoryTotal += finite(item.price());
                categorySoulbound += finite(item.soulboundValue());
                if (item.unpriced()) {
                    unpriced++;
                }
            }
            categories.put(category, new CategoryValue(category, categoryTotal, categorySoulbound, items, unpriced));
            total += categoryTotal;
            soulboundTotal += categorySoulbound;
        }

        return new NetworthResult(nonCosmetic, categories, total, soulboundTotal);
    }

    /** Removes modifier lines already counted on another copy of the same item id. */
    private static ItemValue dedupeModifiers(ItemValue item, Set<String> seen) {
        List<Calculation> retained = new ArrayList<>();
        double duplicatePrice = 0;
        double duplicateSoulboundPortion = 0;
        for (Calculation calculation : item.calculation()) {
            String modifierKey = calculation.type() + ":" + calculation.id();
            if (seen.contains(modifierKey)) {
                duplicatePrice += calculation.price();
                if (calculation.soulbound()) {
                    duplicateSoulboundPortion += calculation.price();
                }
            } else {
                seen.add(modifierKey);
                retained.add(calculation);
            }
        }
        if (retained.size() == item.calculation().size()) {
            return item;
        }
        double price = item.price() - duplicatePrice;
        return new ItemValue(item.category(), item.identity(), item.itemId(), item.customId(), item.name(),
                item.count(), price, item.basePrice(), item.soulboundPortion() - duplicateSoulboundPortion, retained,
                item.soulbound(), item.cosmetic(), item.npcPriced(), !Js.truthy(price), item.petLevel(), item.item());
    }

    /** Known categories in display order, then any others in input order. */
    private static List<String> categoryOrder(NetworthInput input) {
        Set<String> present = new LinkedHashSet<>();
        present.addAll(input.items().keySet());
        present.addAll(input.coins().keySet());
        List<String> order = new ArrayList<>();
        for (String category : NetworthCategories.ALL) {
            if (present.remove(category)) {
                order.add(category);
            }
        }
        order.addAll(present);
        return order;
    }

    private static double finite(double value) {
        return Double.isNaN(value) ? 0 : value;
    }
}
