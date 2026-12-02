package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /stats/coverage}.
 *
 * @param intervals tracked intervals clipped to the range, merged per member, sorted by member then start
 * @param trackedMs total length of the intervals, summed over members
 */
public record CoverageResponse(List<TrackedInterval> intervals, Long trackedMs) {
}
