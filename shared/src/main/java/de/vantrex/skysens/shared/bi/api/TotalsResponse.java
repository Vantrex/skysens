package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /stats/totals}: one row per event type. Rates (profit/hour) are computed by the client from
 * these sums and the {@code time.active} duration of the same range.
 *
 * @param from      the requested range start (epoch millis), or {@code null}
 * @param to        the requested range end (epoch millis), or {@code null}
 * @param trackedMs how much of the range is covered by tracked intervals ({@code /stats/coverage}), summed over members
 * @param rows      per type, sorted by type
 */
public record TotalsResponse(Long from, Long to, Long trackedMs, List<StatRow> rows) {
}
