package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * What the valuation engine needs of one Hypixel item (from the public items resource), mapped 1:1.
 * Absent values are {@code null}.
 *
 * @param category      item category ({@code COSMETIC}, {@code ACCESSORY}, ...), or {@code null}
 * @param npcSellPrice  NPC sell price, or {@code null}
 * @param soulbound     {@code true} if the item is soulbound by definition ({@code SOLO} or {@code COOP})
 * @param soulboundType Hypixel's {@code soulbound} value ({@code SOLO}, {@code COOP}), or {@code null}
 * @param name          item {@code name}, or {@code null}
 * @param tier          rarity ({@code tier}), or {@code null}
 * @param gemstoneSlots {@code gemstone_slots} in item order, with their unlock costs, or {@code null}
 * @param upgradeCosts  {@code upgrade_costs}: one list of costs per star, or {@code null}
 * @param prestige      {@code prestige}: target item id and costs, or {@code null}
 */
public record NetworthCatalogItem(String category, Double npcSellPrice, Boolean soulbound, String soulboundType,
        String name, String tier, List<NetworthGemstoneSlot> gemstoneSlots, List<List<NetworthItemCost>> upgradeCosts,
        NetworthPrestige prestige) {
}
