package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * Body of {@code GET /prices/catalog}.
 *
 * @param fetchedAt epoch millis the backend first downloaded this content (the body, and so its {@code ETag}, only
 *                  changes when Hypixel's data changes); the {@link PriceFeedHeaders#FETCHED_AT} header says when it
 *                  was last confirmed
 * @param items     per Hypixel item id
 */
public record NetworthCatalogResponse(Long fetchedAt, Map<String, NetworthCatalogItem> items) {
}
