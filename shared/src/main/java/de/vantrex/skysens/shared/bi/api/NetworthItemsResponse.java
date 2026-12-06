package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /networth/items}.
 *
 * @param items    current item set sorted by the selected value, at most {@code limit}
 * @param total    items matching the filters (for paging)
 * @param unpriced the unpriced items as a separate short list
 */
public record NetworthItemsResponse(List<NetworthItemDto> items, Long total, List<NetworthItemDto> unpriced) {
}
