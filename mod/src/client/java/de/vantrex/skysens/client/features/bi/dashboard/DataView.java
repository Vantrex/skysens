package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatRow;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The data a tab is built from: either loaded from the backend ({@link DashboardData.BackendView}) or read from the
 * local session cache ({@link DashboardData.LocalView}). Tabs are written once against this interface.
 */
interface DataView {

    StatRow ZERO = new StatRow(null, 0L, 0.0, 0.0, 0L, 0.0, 0.0);

    /** True for the local "this session" view: no charts, no coverage, no history. */
    boolean local();

    /** Totals of one exact type over the range ({@link #ZERO} if none). Legacy import events are taken out. */
    @NotNull StatRow total(@NotNull String type);

    /** Totals of every type in the range, by type. */
    @NotNull Map<String, StatRow> totalsByType();

    /**
     * Rows per {@code key} of one type, largest coins first (then count). Only types the tab asked for; also the id of
     * a {@code DashboardData.BreakdownQuery}.
     */
    @NotNull List<StatRow> breakdown(@NotNull String type);

    /**
     * Chart buckets of the summed series of {@code types} over the range, with "not tracked" spans, or null when
     * there is no chart (local view, or no time axis because nothing was ever tracked).
     */
    @Nullable List<Bar> chart(@NotNull List<String> types, @NotNull ValueFormat format, boolean diverging);

    /**
     * Per-bucket sums of one loaded series ({@code id}: a type of {@code Needs.series} or a {@code SeriesQuery} id) on
     * the grid all line charts of the view share, or null when there is no chart (local view, nothing tracked, not
     * loaded). The grid's bars carry labels, "not tracked" spans and the future part; their values are 0.
     */
    @Nullable SeriesValues series(@NotNull String id);

    /**
     * Values per bucket of {@link #grid}: sums of coins, events and duration, and the newest snapshot reading
     * ({@code NaN} where none, or not requested). {@code hasData}: the backend returned a point for the bucket.
     */
    record SeriesValues(List<Bar> grid, double[] coins, double[] count, double[] duration, double[] last,
                        boolean[] hasData) {
    }

    /** The events of a {@code DashboardData.EventsQuery} by id, newest first (empty if none or not loaded). */
    default @NotNull List<EventDto> events(@NotNull String id) {
        return List.of();
    }

    /** Whether the events query {@code id} had more events than the one page it loaded. */
    default boolean eventsTruncated(@NotNull String id) {
        return false;
    }

    /** Whether the view is the co-op total ({@code member=ALL}): the members' data added up. */
    default boolean coopTotal() {
        return false;
    }

    /** Tracked time in the range (from coverage), or -1 if unknown (local view). */
    long trackedMs();

    /** Length of the past part of the range, or -1 for all time / the local view. */
    long rangeMs();

    /** The newest snapshot of one type (any key), or null. */
    @Nullable SnapshotDto latest(@NotNull String type);

    /** The "before BI" import bucket, or null if it doesn't belong into this view. */
    @Nullable BeforeBi beforeBi();

    /** Small text under a chart of {@code types}: what was left out of that chart, or null. */
    @Nullable String chartNote(@NotNull List<String> types);

    /** Explains the charts of a page as a whole (hatching, time zone), shown once below them, or null. */
    @Nullable String pageNote();

    /** The legacy import: all-time profit and chest totals without a time distribution. */
    record BeforeBi(double profit, @NotNull Map<String, Double> activities, double chestCoins, long chests) {
        boolean isEmpty() {
            return profit == 0 && chests == 0 && activities.isEmpty();
        }
    }
}
