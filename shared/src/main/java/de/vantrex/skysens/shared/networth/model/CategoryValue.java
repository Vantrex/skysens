package de.vantrex.skysens.shared.networth.model;

import java.util.List;

/**
 * One category's value in one run.
 *
 * @param category       category key ({@code NetworthCategories})
 * @param total          everything, soulbound included
 * @param soulboundTotal the soulbound part of {@code total} ("leave soulbound out" = total - soulboundTotal)
 * @param items          every valued item, unpriced ones included (value 0), sorted by price, highest first
 * @param unpricedCount  how many of {@code items} are unpriced
 */
public record CategoryValue(String category, double total, double soulboundTotal, List<ItemValue> items,
        int unpricedCount) {

    public CategoryValue {
        items = List.copyOf(items);
    }
}
