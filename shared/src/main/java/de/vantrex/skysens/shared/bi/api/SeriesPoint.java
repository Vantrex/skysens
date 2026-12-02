package de.vantrex.skysens.shared.bi.api;

/**
 * One bucket of a time series, with the same sums as {@link StatRow}. Buckets without events are left out.
 *
 * @param bucketStart epoch millis of the bucket start (UTC aligned)
 */
public record SeriesPoint(Long bucketStart, Long count, Double amount, Double coins, Long durationMs, Double coinsIn,
        Double coinsOut) {
}
