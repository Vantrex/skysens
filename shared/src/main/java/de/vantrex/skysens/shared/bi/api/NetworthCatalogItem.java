package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * What the valuation engine needs of one Hypixel item (from the public items resource).
 *
 * <p>The structured fields at the end (T077) carry what SkyHelper's rules read: star and prestige costs, gemstone
 * slot unlock costs, the tier and the name. Older readers ignore them.
 *
 * @param category           item category ({@code COSMETIC}, {@code ACCESSORY}, ...), or {@code null}
 * @param npcSellPrice       NPC sell price, or {@code null}
 * @param soulbound          {@code true} if the item is soulbound by definition
 * @param gemstoneSlots      gemstone slot types, or {@code null}
 * @param upgradeCosts       essence star upgrade costs per star, or {@code null} (not read by the engine; see
 *                           {@code upgradeCostDetails})
 * @param prestige           the item id this item prestiges to ({@code prestige.item_id}), or {@code null}
 * @param name               item {@code name}, or {@code null}
 * @param tier               rarity ({@code tier}), or {@code null}
 * @param gemstoneSlotCosts  {@code gemstone_slots} with their unlock costs, or {@code null}
 * @param upgradeCostDetails {@code upgrade_costs} as is: one list of costs per star, or {@code null}
 * @param prestigeCosts      {@code prestige.costs}, or {@code null}
 */
public record NetworthCatalogItem(String category, Double npcSellPrice, Boolean soulbound,
        List<String> gemstoneSlots, List<List<String>> upgradeCosts, String prestige, String name, String tier,
        List<NetworthGemstoneSlot> gemstoneSlotCosts, List<List<NetworthItemCost>> upgradeCostDetails,
        List<NetworthItemCost> prestigeCosts) {

    /** The T075 fields only; the T077 fields are {@code null}. */
    public NetworthCatalogItem(String category, Double npcSellPrice, Boolean soulbound, List<String> gemstoneSlots,
            List<List<String>> upgradeCosts, String prestige) {
        this(category, npcSellPrice, soulbound, gemstoneSlots, upgradeCosts, prestige, null, null, null, null, null);
    }
}
