package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One bucket of {@code GET /networth/series}: the value at the end of the bucket, carried forward.
 *
 * @param bucketStart epoch millis of the bucket start
 * @param categories  per category, same shape as {@code GET /networth/latest}
 */
public record NetworthSeriesPoint(Long bucketStart, List<NetworthCategoryDto> categories) {
}
