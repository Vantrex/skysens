package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /networth/series}.
 *
 * @param profile  profile UUID
 * @param member   the member asked for
 * @param bucket   the {@link SeriesBucket} name
 * @param points   buckets in time order
 * @param timeZone the time zone id the buckets are aligned to
 */
public record NetworthSeriesResponse(String profile, String member, String bucket, List<NetworthSeriesPoint> points,
        String timeZone) {
}
