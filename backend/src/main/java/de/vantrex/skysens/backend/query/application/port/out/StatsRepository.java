package de.vantrex.skysens.backend.query.application.port.out;

import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Aggregates over the {@code event} table. Grouping and sums only on typed columns, never on attributes. */
public interface StatsRepository {

    /** Sums of one group: count, amount, coins, duration, coins in (> 0) and out (< 0); sums are null when empty. */
    record Sums(long count, Double amount, Double coins, Long durationMs, Double coinsIn, Double coinsOut) {
    }

    /** The sums of one {@link de.vantrex.skysens.backend.query.domain.TimeBuckets#SLICE_SECONDS} UTC slice. */
    record SliceSums(long sliceStart, Sums sums) {
    }

    /** The newest SNAPSHOT reading of one member and key in one slice. */
    record SliceReading(long sliceStart, UUID member, String key, Instant at, UUID eventId, double amount) {
    }

    /** A SNAPSHOT reading. */
    record Snapshot(UUID member, String key, Double amount, Instant occurredAt, Map<String, String> attributes) {
    }

    /** Sums per type, sorted by type. */
    List<StatRow> totals(EventScope scope);

    /** Sums of one type per group, by coins descending (no coins last), then count, then group. */
    List<StatRow> breakdown(EventScope scope, String type, StatsGroupBy groupBy, int limit);

    /** Sums of one type (and key, if not {@code null}) per UTC slice, unordered. Slice starts are epoch millis. */
    List<SliceSums> seriesSlices(EventScope scope, String type, String key);

    /** The newest SNAPSHOT with an amount per member, key and UTC slice of one type (and key), unordered. */
    List<SliceReading> newestReadings(EventScope scope, String type, String key);

    /** The latest SNAPSHOT of the type per member and key (ties broken by event id), sorted by key then member. */
    List<Snapshot> latest(EventScope scope, String type, String key);
}
