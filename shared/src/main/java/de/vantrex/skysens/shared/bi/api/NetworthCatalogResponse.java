package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * Body of {@code GET /prices/catalog}.
 *
 * @param fetchedAt epoch millis the backend downloaded the items resource
 * @param items     per Hypixel item id
 */
public record NetworthCatalogResponse(Long fetchedAt, Map<String, NetworthCatalogItem> items) {
}
