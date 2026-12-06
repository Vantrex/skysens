package de.vantrex.skysens.shared.networth.catalog;

import java.util.Map;
import java.util.Optional;

/**
 * Item data from Hypixel's public items resource, by Hypixel id. Without a catalog the engine still runs; rules that
 * need it (essence stars, gemstone slots, cosmetic by category, NPC fallback) find nothing.
 */
@FunctionalInterface
public interface ItemCatalog {

    /** A catalog that knows no items. */
    ItemCatalog EMPTY = id -> Optional.empty();

    Optional<CatalogItem> find(String id);

    /** A catalog over a fixed map. */
    static ItemCatalog of(Map<String, CatalogItem> items) {
        return id -> id == null ? Optional.empty() : Optional.ofNullable(items.get(id));
    }
}
