package de.vantrex.skysens.shared.bi.api;

/**
 * Bucket size of {@code GET /stats/series} ({@link QueryParams#BUCKET}, case-insensitive). Persisted names. Buckets
 * are aligned in UTC; weeks start on Monday 00:00 UTC.
 */
public enum SeriesBucket {
    HOUR(3_600_000L),
    DAY(86_400_000L),
    WEEK(604_800_000L);

    private final long millis;

    SeriesBucket(long millis) {
        this.millis = millis;
    }

    /** Length of one bucket in milliseconds. */
    public long millis() {
        return millis;
    }
}
