package de.vantrex.skysens.shared.networth.catalog;

import java.util.List;

/**
 * What the valuation rules need of one item from Hypixel's public items resource. Absent data is {@code null}
 * (SkyHelper distinguishes absent from empty in a few rules).
 *
 * @param id            Hypixel item id
 * @param name          item name, or {@code null}
 * @param category      {@code COSMETIC}, {@code ACCESSORY}, {@code MEMENTO}, ..., or {@code null}
 * @param tier          rarity ({@code LEGENDARY}), or {@code null}
 * @param npcSellPrice  NPC sell price, or {@code null}
 * @param soulbound     soulbound by definition
 * @param gemstoneSlots {@code gemstone_slots}, or {@code null}
 * @param upgradeCosts  {@code upgrade_costs}: one list of costs per essence star, or {@code null}
 * @param prestigeItem  {@code prestige.item_id}, or {@code null}
 * @param prestigeCosts {@code prestige.costs}, or {@code null}
 */
public record CatalogItem(String id, String name, String category, String tier, Double npcSellPrice,
        boolean soulbound, List<GemstoneSlot> gemstoneSlots, List<List<ItemCost>> upgradeCosts, String prestigeItem,
        List<ItemCost> prestigeCosts) {

    /** An item the catalog doesn't know: SkyHelper's {@code {}}. */
    public static final CatalogItem UNKNOWN = new CatalogItem(null, null, null, null, null, false, null, null, null,
            null);
}
