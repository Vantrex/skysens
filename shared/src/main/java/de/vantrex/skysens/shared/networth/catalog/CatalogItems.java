package de.vantrex.skysens.shared.networth.catalog;

import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the engine's {@link ItemCatalog} from the backend's catalog feed ({@code GET /prices/catalog}). */
public final class CatalogItems {

    /** A catalog over the feed's items (converted once). */
    public static ItemCatalog fromFeed(Map<String, NetworthCatalogItem> items) {
        Map<String, CatalogItem> converted = new HashMap<>();
        if (items != null) {
            items.forEach((id, item) -> {
                if (id != null && item != null) {
                    converted.put(id, fromDto(id, item));
                }
            });
        }
        return ItemCatalog.of(Map.copyOf(converted));
    }

    /** One feed item as a catalog entry. */
    public static CatalogItem fromDto(String id, NetworthCatalogItem item) {
        return new CatalogItem(
                id,
                item.name(),
                item.category(),
                item.tier(),
                item.npcSellPrice(),
                Boolean.TRUE.equals(item.soulbound()),
                item.gemstoneSlots() == null ? null : item.gemstoneSlots().stream().map(CatalogItems::slot).toList(),
                item.upgradeCosts() == null ? null : item.upgradeCosts().stream().map(CatalogItems::costs).toList(),
                item.prestige() == null ? null : item.prestige().itemId(),
                item.prestige() == null ? null : costs(item.prestige().costs()));
    }

    private static GemstoneSlot slot(NetworthGemstoneSlot slot) {
        return new GemstoneSlot(slot.slotType(), costs(slot.costs()));
    }

    private static List<ItemCost> costs(List<NetworthItemCost> costs) {
        if (costs == null) {
            return null;
        }
        return costs.stream().map(cost -> new ItemCost(cost.type(), cost.essenceType(), cost.itemId(),
                cost.amount() == null ? 0 : cost.amount(), cost.coins() == null ? 0 : cost.coins())).toList();
    }

    private CatalogItems() {
    }
}
