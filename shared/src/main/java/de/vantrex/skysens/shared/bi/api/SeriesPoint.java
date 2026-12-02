package de.vantrex.skysens.shared.bi.api;

/**
 * One bucket of a time series, with the same sums as {@link StatRow}. Buckets without events are left out.
 *
 * @param bucketStart epoch millis of the bucket start (aligned in the requested time zone)
 * @param last        only with {@link QueryParams#LAST}: the amount of the newest {@code SNAPSHOT} in the bucket of
 *                    every member and key that has one there, summed (e.g. the purse at the end of the bucket);
 *                    {@code null} without the parameter or when the bucket has no snapshot
 */
public record SeriesPoint(Long bucketStart, Long count, Double amount, Double coins, Long durationMs, Double coinsIn,
        Double coinsOut, Double last) {

    /** A point without {@link #last()}. */
    public SeriesPoint(Long bucketStart, Long count, Double amount, Double coins, Long durationMs, Double coinsIn,
            Double coinsOut) {
        this(bucketStart, count, amount, coins, durationMs, coinsIn, coinsOut, null);
    }
}
