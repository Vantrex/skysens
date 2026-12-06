package de.vantrex.skysens.shared.networth.catalog;

/**
 * One cost entry of Hypixel's items resource ({@code upgrade_costs}, {@code prestige.costs},
 * {@code gemstone_slots[].costs}).
 *
 * @param type        {@code ESSENCE}, {@code ITEM} or {@code COINS}
 * @param essenceType essence type ({@code WITHER}) for {@code ESSENCE}, else {@code null}
 * @param itemId      item id for {@code ITEM}, else {@code null}
 * @param amount      amount of essence or items (0 if absent)
 * @param coins       coins for {@code COINS} (0 if absent)
 */
public record ItemCost(String type, String essenceType, String itemId, double amount, double coins) {

    public static ItemCost essence(String essenceType, double amount) {
        return new ItemCost("ESSENCE", essenceType, null, amount, 0);
    }

    public static ItemCost item(String itemId, double amount) {
        return new ItemCost("ITEM", null, itemId, amount, 0);
    }

    public static ItemCost coins(double coins) {
        return new ItemCost("COINS", null, null, 0, coins);
    }
}
