package de.vantrex.skysens.shared.bi.api;

/**
 * One category of one member in {@link NetworthApiResponse}.
 *
 * @param category {@code NetworthCategories} key or {@link NetworthApi#CATEGORY_OTHER}
 * @param state    {@link NetworthApi#STATE_OK}, {@link NetworthApi#STATE_API_OFF} or
 *                 {@link NetworthApi#STATE_NOT_FETCHED}; values are {@code null} unless OK
 * @param values   the 8 numbers, as in the tracker's categories
 * @param items    items valued (all run)
 * @param unpriced items without a price (valued 0)
 */
public record NetworthApiCategoryDto(String category, String state, NetworthValues values, Integer items,
        Integer unpriced) {
}
