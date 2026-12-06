package de.vantrex.skysens.shared.bi.api;

/**
 * One category of {@code GET /networth/latest}.
 *
 * @param category one of {@code NetworthCategories}
 * @param values   the 8 numbers
 * @param items    items counted, or {@code null} when not recorded
 * @param unpriced items without a price, or {@code null}
 * @param readAt   epoch millis of the reading
 * @param lastSeen oldest container reading in the category (epoch millis), or {@code null}
 */
public record NetworthCategoryDto(String category, NetworthValues values, Long items, Long unpriced, Long readAt,
        Long lastSeen) {
}
