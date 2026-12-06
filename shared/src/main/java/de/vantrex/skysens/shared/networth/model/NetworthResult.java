package de.vantrex.skysens.shared.networth.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Result of one run over a whole profile.
 *
 * @param nonCosmetic    {@code true} for the non-cosmetic run
 * @param categories     per category key, in input order
 * @param total          sum of all categories, coins included
 * @param soulboundTotal sum of the categories' soulbound parts
 */
public record NetworthResult(boolean nonCosmetic, Map<String, CategoryValue> categories, double total,
        double soulboundTotal) {

    public NetworthResult {
        categories = Collections.unmodifiableMap(new LinkedHashMap<>(categories));
    }

    /** {@code total - soulboundTotal}. */
    public double unsoulboundTotal() {
        return total - soulboundTotal;
    }
}
