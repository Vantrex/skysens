package de.vantrex.skysens.shared.bi.api;

/**
 * Bucket size of {@code GET /stats/series} ({@link QueryParams#BUCKET}, case-insensitive). Persisted names. Buckets
 * are aligned in the requested time zone ({@link QueryParams#TZ}, default UTC); weeks start on Monday 00:00 local
 * time. Around a DST change a DAY has 23 or 25 hours.
 */
public enum SeriesBucket {
    HOUR,
    DAY,
    WEEK
}
