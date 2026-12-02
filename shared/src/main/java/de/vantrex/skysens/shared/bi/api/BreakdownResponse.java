package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /stats/breakdown}.
 *
 * @param type    the event type
 * @param groupBy the {@link StatsGroupBy} name
 * @param rows    per group, sorted by coins (highest first, groups without coins last), then count
 */
public record BreakdownResponse(String type, String groupBy, List<StatRow> rows) {
}
