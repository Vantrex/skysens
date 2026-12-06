package de.vantrex.skysens.shared.networth.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What to value: items per category and coin balances per category ({@code NetworthCategories} keys; the engine
 * doesn't check them). Duplicates across containers (an item seen in two places) must already be removed by the
 * caller: the engine values every item it is given.
 *
 * @param items per category, the items in it
 * @param coins per coin category ({@code PURSE}, {@code BANK_COOP}, {@code BANK_PERSONAL}), the balance
 */
public record NetworthInput(Map<String, List<NwItem>> items, Map<String, Double> coins) {

    public NetworthInput {
        items = items == null ? Map.of() : new LinkedHashMap<>(items);
        coins = coins == null ? Map.of() : new LinkedHashMap<>(coins);
    }
}
