package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /stats/series}.
 *
 * @param type   the event type
 * @param key    the key filter, or {@code null}
 * @param bucket the {@link SeriesBucket} name
 * @param points   non-empty buckets in time order
 * @param timeZone the time zone id the buckets are aligned to
 */
public record SeriesResponse(String type, String key, String bucket, List<SeriesPoint> points, String timeZone) {
}
