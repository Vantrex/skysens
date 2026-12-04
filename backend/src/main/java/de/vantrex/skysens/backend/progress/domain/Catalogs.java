package de.vantrex.skysens.backend.progress.domain;

import java.util.List;

/**
 * Hypixel's lists of collections and minion types (from {@code /v2/resources/skyblock/collections} and
 * {@code /v2/resources/skyblock/items}; no key needed). Without them, progress still shows the profile's amounts, only
 * without names and tiers.
 *
 * @param collections collection categories in Hypixel's order
 * @param minions     minion types
 */
public record Catalogs(List<Category> collections, List<MinionType> minions) {

    /** No lists loaded yet. */
    public static final Catalogs EMPTY = new Catalogs(List.of(), List.of());

    public Catalogs {
        collections = List.copyOf(collections);
        minions = List.copyOf(minions);
    }

    /**
     * A collection category.
     *
     * @param id    {@code FARMING}, ...
     * @param items its collections in Hypixel's order
     */
    public record Category(String id, List<CollectionInfo> items) {

        public Category {
            items = List.copyOf(items);
        }
    }

    /**
     * One collection.
     *
     * @param id          collection id ({@code WHEAT}, {@code INK_SACK:3})
     * @param name        display name
     * @param tierAmounts amount required per tier, ascending (tier 1 first)
     */
    public record CollectionInfo(String id, String name, List<Long> tierAmounts) {

        public CollectionInfo {
            tierAmounts = List.copyOf(tierAmounts);
        }
    }

    /**
     * One minion type.
     *
     * @param id      generator id ({@code WHEAT})
     * @param name    display name without tier ({@code Wheat Minion})
     * @param maxTier highest tier
     */
    public record MinionType(String id, String name, int maxTier) {
    }
}
