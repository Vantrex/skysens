package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * What the valuation engine needs of one Hypixel item (from the public items resource).
 *
 * @param category      item category ({@code COSMETIC}, {@code ACCESSORY}, ...), or {@code null}
 * @param npcSellPrice  NPC sell price, or {@code null}
 * @param soulbound     {@code true} if the item is soulbound by definition
 * @param gemstoneSlots gemstone slot types, or {@code null}
 * @param upgradeCosts  essence star upgrade costs per star, or {@code null}
 * @param prestige      the item id this item prestiges from/to, or {@code null}
 */
public record NetworthCatalogItem(String category, Double npcSellPrice, Boolean soulbound,
        List<String> gemstoneSlots, List<List<String>> upgradeCosts, String prestige) {
}
