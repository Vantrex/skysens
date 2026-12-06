package de.vantrex.skysens.backend.prices.adapter.out.http;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;
import de.vantrex.skysens.shared.bi.api.NetworthPrestige;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The parts of Hypixel's items resource the valuation engine needs, and their mapping to
 * {@link NetworthCatalogItem}. Every other field (material, skin, stats, requirements, ...) is skipped while parsing.
 */
final class HypixelItemsJson {

    private HypixelItemsJson() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ItemsBody(Boolean success, List<ItemJson> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ItemJson(String id, String name, String category, String tier,
            @JsonProperty("npc_sell_price") Double npcSellPrice, String soulbound,
            @JsonProperty("gemstone_slots") List<SlotJson> gemstoneSlots,
            @JsonProperty("upgrade_costs") List<List<CostJson>> upgradeCosts, PrestigeJson prestige) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SlotJson(@JsonProperty("slot_type") String slotType, List<CostJson> costs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PrestigeJson(@JsonProperty("item_id") String itemId, List<CostJson> costs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CostJson(String type, @JsonProperty("essence_type") String essenceType,
            @JsonProperty("item_id") String itemId, Integer amount, Double coins) {
    }

    /** Per item id, in Hypixel's order; items without an id are skipped, a repeated id keeps the first. */
    static Map<String, NetworthCatalogItem> catalog(List<ItemJson> items) {
        Map<String, NetworthCatalogItem> catalog = new LinkedHashMap<>();
        for (ItemJson item : items) {
            if (item == null || item.id() == null || item.id().isBlank()) {
                continue;
            }
            catalog.putIfAbsent(item.id(), item(item));
        }
        return catalog;
    }

    static NetworthCatalogItem item(ItemJson item) {
        String soulboundType = blankToNull(item.soulbound());
        List<NetworthGemstoneSlot> slots = null;
        if (item.gemstoneSlots() != null) {
            slots = new ArrayList<>(item.gemstoneSlots().size());
            for (SlotJson slot : item.gemstoneSlots()) {
                if (slot != null) {
                    slots.add(new NetworthGemstoneSlot(slot.slotType(), costs(slot.costs())));
                }
            }
        }
        List<List<NetworthItemCost>> upgradeCosts = null;
        if (item.upgradeCosts() != null) {
            upgradeCosts = new ArrayList<>(item.upgradeCosts().size());
            for (List<CostJson> star : item.upgradeCosts()) {
                List<NetworthItemCost> costs = costs(star);
                upgradeCosts.add(costs == null ? List.of() : costs);
            }
        }
        PrestigeJson prestige = item.prestige();
        return new NetworthCatalogItem(item.category(), item.npcSellPrice(), soulboundType == null ? null : true,
                soulboundType, item.name(), item.tier(), slots, upgradeCosts,
                prestige == null ? null : new NetworthPrestige(prestige.itemId(), costs(prestige.costs())));
    }

    /** Hypixel's cost objects 1:1; {@code null} stays {@code null} (a gemstone slot without costs is free). */
    private static List<NetworthItemCost> costs(List<CostJson> costs) {
        if (costs == null) {
            return null;
        }
        List<NetworthItemCost> result = new ArrayList<>(costs.size());
        for (CostJson cost : costs) {
            if (cost != null) {
                result.add(new NetworthItemCost(cost.type(), cost.essenceType(), cost.itemId(), cost.amount(),
                        cost.coins()));
            }
        }
        return result;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
