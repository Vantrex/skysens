package de.vantrex.skysens.shared.bi.api;

/**
 * One cost object of Hypixel's items resource, as it is there ({@code upgrade_costs[][]}, {@code prestige.costs[]},
 * {@code gemstone_slots[].costs[]}).
 *
 * @param type        {@code ESSENCE}, {@code ITEM} or {@code COINS}
 * @param essenceType {@code essence_type} ({@code WITHER}) for {@code ESSENCE}, else {@code null}
 * @param itemId      {@code item_id} for {@code ITEM}, else {@code null}
 * @param amount      {@code amount} (essence or items), or {@code null}
 * @param coins       {@code coins} for {@code COINS}, or {@code null}
 */
public record NetworthItemCost(String type, String essenceType, String itemId, Integer amount, Double coins) {
}
