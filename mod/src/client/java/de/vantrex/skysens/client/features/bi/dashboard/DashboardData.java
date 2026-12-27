package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiQueryService.Scope;
import de.vantrex.skysens.client.bi.BiSessionCache;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.StoredEvent;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesPoint;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.api.TrackedInterval;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Loads what one tab needs from the backend (all requests at once, off the client thread through
 * {@link BiQueryService}) and turns it into a {@link DataView}. The screen polls {@link Load#poll()} every frame;
 * nothing here ever waits on a future.
 */
final class DashboardData {

    /** Rows per breakdown request. */
    static final int BREAKDOWN_LIMIT = 50;
    /** Types of the legacy import that are summed and so must not count twice. */
    static final String IMPORT_TYPES = EventTypes.PROFIT_GAIN + "," + EventTypes.DROP_CHEST;

    private DashboardData() {
    }

    /**
     * What a tab asks for besides the totals and the coverage, which are always loaded. {@code series}: whole types
     * (id = the type); {@code queries}: series of one key or with the newest snapshot per bucket.
     */
    record Needs(List<String> breakdowns, List<String> series, List<String> latest, List<SeriesQuery> queries,
                 List<BreakdownQuery> breakdownQueries, List<EventsQuery> eventQueries) {
        Needs(List<String> breakdowns, List<String> series, List<String> latest) {
            this(breakdowns, series, latest, List.of(), List.of(), List.of());
        }

        Needs(List<String> breakdowns, List<String> series, List<String> latest, List<SeriesQuery> queries) {
            this(breakdowns, series, latest, queries, List.of(), List.of());
        }

        static Needs none() {
            return new Needs(List.of(), List.of(), List.of());
        }
    }

    /**
     * One series request: {@code type}, optionally of one {@code key}; {@code last}: with the newest SNAPSHOT reading
     * of each bucket. {@code id} names it for {@link DataView#series(String)}.
     */
    record SeriesQuery(String id, String type, @Nullable String key, @Nullable String attr, boolean last) {
        SeriesQuery(String id, String type, @Nullable String key, boolean last) {
            this(id, type, key, null, last);
        }
    }

    /** A breakdown by key of {@code type}, of the events with attribute pair {@code attr} ({@code name:value}). */
    record BreakdownQuery(String id, String type, String attr) {
    }

    /**
     * The newest raw events of {@code types} in the range (paged, at most {@code limit}), optionally only those
     * with attribute pair {@code attr}. For "since" counters, which need the order of events.
     */
    record EventsQuery(String id, String types, @Nullable String attr, int limit) {
    }

    /** Result of {@link Load#poll()}: exactly one of the fields is set, or none while loading. */
    record State(@Nullable DataView view, @Nullable BiQueryService.QueryException problem) {
        boolean loading() {
            return view == null && problem == null;
        }
    }

    // ------------------------------------------------------------------ backend load

    /** All requests of one tab, range, profile and member ({@link Scope#member()}). */
    static final class Load {
        private final DashboardRange range;
        private final Scope scope;
        private final long now;
        private final ZoneId zone;
        private final CompletableFuture<TotalsResponse> totals;
        private final CompletableFuture<CoverageResponse> coverage;
        private final Map<String, CompletableFuture<BreakdownResponse>> breakdowns = new LinkedHashMap<>();
        private final Map<String, CompletableFuture<SeriesResponse>> series = new LinkedHashMap<>();
        private final Map<String, SeriesQuery> queryById = new LinkedHashMap<>();
        private final Map<String, CompletableFuture<BreakdownResponse>> attrBreakdowns = new LinkedHashMap<>();
        private final Map<String, CompletableFuture<EventPage>> events = new LinkedHashMap<>();
        private final Map<String, CompletableFuture<LatestResponse>> latest = new LinkedHashMap<>();
        private final @Nullable CompletableFuture<List<EventDto>> imports;
        private final List<CompletableFuture<?>> all = new ArrayList<>();
        private @Nullable State state;

        Load(BiQueryService queries, DashboardRange range, @Nullable String profile, @Nullable String member,
             Needs needs, long now) {
            this.range = range;
            this.now = now;
            this.zone = ZoneId.systemDefault();
            this.scope = new Scope(profile, range.from(now, zone), range.to(zone), member);
            // the newest reading up to the end of the range (a past custom range: as of its end), however old
            final Scope latestScope = new Scope(profile, null, range.to(zone), member);
            totals = add(queries.totals(scope, null));
            coverage = add(queries.coverage(scope));
            for (String type : needs.breakdowns()) {
                breakdowns.put(type, add(queries.breakdown(scope, type, StatsGroupBy.KEY, BREAKDOWN_LIMIT)));
            }
            final SeriesBucket bucket = Objects.requireNonNull(range.bucket());
            for (String type : needs.series()) {
                series.put(type, add(queries.series(scope, type, bucket)));
            }
            for (SeriesQuery query : needs.queries()) {
                queryById.put(query.id(), query);
                series.put(query.id(), add(queries.series(scope, query.type(), query.key(), query.attr(), bucket,
                        query.last())));
            }
            for (BreakdownQuery query : needs.breakdownQueries()) {
                attrBreakdowns.put(query.id(), add(queries.breakdown(scope, query.type(), StatsGroupBy.KEY,
                        BREAKDOWN_LIMIT, query.attr())));
            }
            for (EventsQuery query : needs.eventQueries()) {
                events.put(query.id(), add(queries.eventsUpTo(scope, query.types(), query.attr(), query.limit())));
            }
            for (String type : needs.latest()) {
                latest.put(type, add(queries.latest(latestScope, type)));
            }
            // the import has no profile: it is only part of the "all profiles" and "unknown profile" views
            imports = profile == null || QueryParams.PROFILE_UNKNOWN.equals(profile)
                    ? add(queries.legacyImportEvents(IMPORT_TYPES)) : null;
        }

        private <T> CompletableFuture<T> add(CompletableFuture<T> future) {
            all.add(future);
            return future;
        }

        /** Never blocks: loading until every request is done, then the view or the first problem. */
        State poll() {
            if (state != null) {
                return state;
            }
            for (CompletableFuture<?> future : all) {
                if (!future.isDone()) {
                    return new State(null, null);
                }
            }
            for (CompletableFuture<?> future : all) {
                if (future.isCompletedExceptionally()) {
                    state = new State(null, problemOf(future));
                    return state;
                }
            }
            state = new State(new BackendView(this), null);
            return state;
        }

        static BiQueryService.QueryException problemOf(CompletableFuture<?> future) {
            try {
                future.join();
            } catch (RuntimeException e) {
                final BiQueryService.QueryException problem = BiQueryService.problemOf(e);
                if (problem != null) {
                    return problem;
                }
                return new BiQueryService.QueryException(BiQueryService.Problem.UNREACHABLE, String.valueOf(
                        e.getCause() == null ? e : e.getCause()));
            }
            throw new IllegalStateException("not failed");
        }
    }

    // ------------------------------------------------------------------ backend view

    /** A {@link DataView} over loaded backend responses, with the legacy import taken out of every ranged number. */
    static final class BackendView implements DataView {
        private final Load load;
        private final Map<String, StatRow> totals = new LinkedHashMap<>();
        private final List<long[]> intervals = new ArrayList<>();
        private final long trackedMs;
        /** Import events whose import time lies in the range: subtracted from totals, breakdowns and charts. */
        private final List<EventDto> importsInRange = new ArrayList<>();
        private final @Nullable BeforeBi beforeBi;
        private final Map<String, List<StatRow>> breakdowns = new HashMap<>();
        private ZoneId chartZone;
        private boolean zoneFallback;

        BackendView(Load load) {
            this.load = load;
            this.chartZone = load.zone;
            final List<EventDto> imports = load.imports == null ? List.of() : load.imports.join();
            final Long from = load.scope.from();
            final Long to = load.scope.to();
            for (EventDto event : imports) {
                if (event.occurredAt() != null && (from == null || event.occurredAt() >= from)
                        && (to == null || event.occurredAt() < to)) {
                    importsInRange.add(event);
                }
            }
            beforeBi = load.range.allTime() && !imports.isEmpty() ? beforeBi(imports) : null;
            final TotalsResponse response = load.totals.join();
            if (response.rows() != null) {
                for (StatRow row : response.rows()) {
                    if (row.group() != null) {
                        totals.put(row.group(), subtract(row, row.group(), null));
                    }
                }
            }
            final CoverageResponse coverage = load.coverage.join();
            if (coverage.intervals() != null) {
                for (TrackedInterval interval : coverage.intervals()) {
                    if (interval.from() != null) {
                        intervals.add(new long[]{interval.from(),
                                interval.to() == null ? load.now : interval.to()});
                    }
                }
            }
            intervals.sort(Comparator.comparingLong(a -> a[0]));
            trackedMs = coverage.trackedMs() != null ? coverage.trackedMs()
                    : response.trackedMs() == null ? 0 : response.trackedMs();
            for (Map.Entry<String, CompletableFuture<BreakdownResponse>> entry : load.breakdowns.entrySet()) {
                final List<StatRow> rows = new ArrayList<>();
                final BreakdownResponse breakdown = entry.getValue().join();
                if (breakdown.rows() != null) {
                    for (StatRow row : breakdown.rows()) {
                        final StatRow adjusted = subtract(row, entry.getKey(), row.group());
                        if (adjusted.count() != null && adjusted.count() > 0) {
                            rows.add(adjusted);
                        }
                    }
                }
                rows.sort(BY_COINS);
                breakdowns.put(entry.getKey(), rows);
            }
            // attribute-filtered breakdowns: the import has no such attributes, nothing to take out
            for (Map.Entry<String, CompletableFuture<BreakdownResponse>> entry : load.attrBreakdowns.entrySet()) {
                final BreakdownResponse breakdown = entry.getValue().join();
                final List<StatRow> rows = breakdown.rows() == null ? new ArrayList<>()
                        : new ArrayList<>(breakdown.rows());
                rows.sort(BY_COINS);
                breakdowns.put(entry.getKey(), rows);
            }
        }

        @Override
        public @NotNull List<EventDto> events(@NotNull String id) {
            final CompletableFuture<EventPage> future = load.events.get(id);
            if (future == null || future.join().events() == null) {
                return List.of();
            }
            final List<EventDto> out = new ArrayList<>();
            for (StoredEvent stored : future.join().events()) {
                if (stored.event() != null) {
                    out.add(stored.event());
                }
            }
            return out;
        }

        @Override
        public boolean eventsTruncated(@NotNull String id) {
            final CompletableFuture<EventPage> future = load.events.get(id);
            if (future == null) {
                return false;
            }
            final String next = future.join().nextCursor();
            return next != null && !next.isEmpty();
        }

        private static BeforeBi beforeBi(List<EventDto> imports) {
            double overall = 0;
            boolean hasOverall = false;
            double activitySum = 0;
            final Map<String, Double> activities = new LinkedHashMap<>();
            double chestCoins = 0;
            long chests = 0;
            for (EventDto event : imports) {
                final double coins = event.coins() == null ? 0 : event.coins();
                if (EventTypes.PROFIT_GAIN.equals(event.type())) {
                    final String scope = event.attributes() == null ? null
                            : event.attributes().get(AttributeKeys.LEGACY_SCOPE);
                    if ("overall".equals(scope) || "ALL_TIME".equals(event.key())) {
                        overall += coins;
                        hasOverall = true;
                    } else {
                        activitySum += coins;
                        activities.merge(event.key() == null ? "Other" : event.key(), coins, Double::sum);
                    }
                } else if (EventTypes.DROP_CHEST.equals(event.type())) {
                    chestCoins += coins;
                    chests += event.amount() == null ? 1 : Math.round(event.amount());
                }
            }
            // "overall" already contains the activities: never add both
            return new BeforeBi(hasOverall ? overall : activitySum, activities, chestCoins, chests);
        }

        /** {@code row} minus the import events of {@code type} (and {@code key}, if given) in the range. */
        private StatRow subtract(StatRow row, String type, @Nullable String key) {
            long count = row.count() == null ? 0 : row.count();
            double amount = row.amount() == null ? 0 : row.amount();
            double coins = row.coins() == null ? 0 : row.coins();
            double in = row.coinsIn() == null ? 0 : row.coinsIn();
            double out = row.coinsOut() == null ? 0 : row.coinsOut();
            boolean changed = false;
            for (EventDto event : importsInRange) {
                if (!type.equals(event.type()) || (key != null && !key.equals(event.key()))) {
                    continue;
                }
                changed = true;
                final double c = event.coins() == null ? 0 : event.coins();
                count--;
                amount -= event.amount() == null ? 0 : event.amount();
                coins -= c;
                if (c > 0) {
                    in -= c;
                } else {
                    out -= c;
                }
            }
            if (!changed) {
                return row;
            }
            return new StatRow(row.group(), Math.max(0, count), amount, coins, row.durationMs(), in, out);
        }

        @Override
        public boolean local() {
            return false;
        }

        @Override
        public @NotNull StatRow total(@NotNull String type) {
            return totals.getOrDefault(type, ZERO);
        }

        @Override
        public @NotNull Map<String, StatRow> totalsByType() {
            return totals;
        }

        @Override
        public @NotNull List<StatRow> breakdown(@NotNull String type) {
            return breakdowns.getOrDefault(type, List.of());
        }

        @Override
        public @Nullable List<Bar> chart(@NotNull List<String> types, @NotNull ValueFormat format, boolean diverging) {
            final SeriesBucket bucket = Objects.requireNonNull(load.range.bucket());
            // merge the series of every type per bucket start; the import events come out of their bucket
            final Map<Long, double[]> values = new HashMap<>();
            final Map<Long, Boolean> present = new HashMap<>();
            ZoneId zone = load.zone;
            long first = Long.MAX_VALUE;
            for (String type : types) {
                final CompletableFuture<SeriesResponse> future = load.series.get(type);
                if (future == null) {
                    continue;
                }
                final SeriesResponse response = future.join();
                zone = zoneOf(response);
                if (response.points() == null) {
                    continue;
                }
                for (SeriesPoint point : response.points()) {
                    if (point.bucketStart() == null) {
                        continue;
                    }
                    final double[] v = values.computeIfAbsent(point.bucketStart(), k -> new double[3]);
                    v[0] += point.coinsIn() == null ? 0 : point.coinsIn();
                    v[1] += point.coinsOut() == null ? 0 : Math.abs(point.coinsOut());
                    v[2] += switch (format) {
                        case COINS -> point.coins() == null ? 0 : point.coins();
                        case DURATION -> point.durationMs() == null ? 0 : point.durationMs();
                        case COUNT, DECIMAL -> point.count() == null ? 0 : point.count();
                    };
                    present.put(point.bucketStart(), true);
                    first = Math.min(first, point.bucketStart());
                }
            }
            chartZone = zone;
            final Long from = load.scope.from();
            long gridFrom;
            if (from != null) {
                gridFrom = from;
            } else {
                for (long[] interval : intervals) {
                    first = Math.min(first, interval[0]);
                }
                if (first == Long.MAX_VALUE) {
                    return null; // all time, but nothing tracked and no data: no time axis
                }
                final long earliest = DashboardRange.bucketStart(Instant.ofEpochMilli(load.now).atZone(zone),
                        SeriesBucket.WEEK).minusWeeks(DashboardRange.MAX_ALL_WEEKS - 1L).toInstant().toEpochMilli();
                gridFrom = Math.max(first, earliest);
            }
            final List<Long> grid = DashboardRange.grid(gridFrom, gridEnd(bucket, zone), bucket, zone);
            final double[][] buckets = new double[grid.size() - 1][3];
            final boolean[] hasData = new boolean[grid.size() - 1];
            for (Map.Entry<Long, double[]> entry : values.entrySet()) {
                final int index = indexOf(grid, entry.getKey());
                if (index >= 0) {
                    for (int i = 0; i < 3; i++) {
                        buckets[index][i] += entry.getValue()[i];
                    }
                    hasData[index] = true;
                }
            }
            if (format == ValueFormat.COINS) {
                for (EventDto event : importsInRange) {
                    if (!types.contains(event.type()) || event.occurredAt() == null) {
                        continue;
                    }
                    final int index = indexOf(grid, event.occurredAt());
                    if (index >= 0) {
                        final double c = event.coins() == null ? 0 : event.coins();
                        buckets[index][2] -= c;
                        if (c > 0) {
                            buckets[index][0] -= c;
                        } else {
                            buckets[index][1] -= Math.abs(c);
                        }
                    }
                }
            }
            final List<Bar> bars = new ArrayList<>();
            for (int i = 0; i + 1 < grid.size(); i++) {
                final long start = grid.get(i);
                final long end = grid.get(i + 1);
                final double up;
                final double down;
                if (diverging) {
                    up = Math.max(0, buckets[i][0]);
                    down = Math.max(0, buckets[i][1]);
                } else {
                    up = Math.max(0, buckets[i][2]);
                    down = Math.max(0, -buckets[i][2]);
                }
                bars.add(new Bar(start, end, DashboardRange.axisLabel(start, bucket, zone),
                        DashboardRange.tooltipLabel(start, end, bucket, zone), up, down,
                        untracked(start, end), futureFrom(start, end), hasData[i]));
            }
            return bars;
        }

        private @Nullable List<Long> grid;
        private final Map<String, SeriesValues> seriesValues = new HashMap<>();

        @Override
        public @Nullable SeriesValues series(@NotNull String id) {
            final CompletableFuture<SeriesResponse> future = load.series.get(id);
            if (future == null) {
                return null;
            }
            final SeriesValues cached = seriesValues.get(id);
            if (cached != null) {
                return cached;
            }
            final List<Long> starts = sharedGrid();
            if (starts == null) {
                return null;
            }
            final SeriesBucket bucket = Objects.requireNonNull(load.range.bucket());
            final int n = starts.size() - 1;
            final double[] coins = new double[n];
            final double[] count = new double[n];
            final double[] duration = new double[n];
            final double[] last = new double[n];
            Arrays.fill(last, Double.NaN);
            final boolean[] hasData = new boolean[n];
            final long[] lastAt = new long[n];
            final SeriesResponse response = future.join();
            if (response.points() != null) {
                for (SeriesPoint point : response.points()) {
                    if (point.bucketStart() == null) {
                        continue;
                    }
                    final int index = indexOf(starts, point.bucketStart());
                    if (index < 0) {
                        continue;
                    }
                    hasData[index] = true;
                    coins[index] += point.coins() == null ? 0 : point.coins();
                    count[index] += point.count() == null ? 0 : point.count();
                    duration[index] += point.durationMs() == null ? 0 : point.durationMs();
                    if (point.last() != null && point.bucketStart() >= lastAt[index]) {
                        last[index] = point.last();
                        lastAt[index] = point.bucketStart();
                    }
                }
            }
            // the import events come out of their bucket, like in the bar charts
            final SeriesQuery query = load.queryById.get(id);
            final String type = query == null ? id : query.type();
            final String key = query == null ? null : query.key();
            final boolean filtered = query != null && query.attr() != null;
            for (EventDto event : filtered ? List.<EventDto>of() : importsInRange) {
                if (!type.equals(event.type()) || event.occurredAt() == null
                        || (key != null && !key.equals(event.key()))) {
                    continue;
                }
                final int index = indexOf(starts, event.occurredAt());
                if (index >= 0) {
                    coins[index] -= event.coins() == null ? 0 : event.coins();
                    count[index] -= 1;
                }
            }
            final List<Bar> bars = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                final long start = starts.get(i);
                final long end = starts.get(i + 1);
                bars.add(new Bar(start, end, DashboardRange.axisLabel(start, bucket, chartZone),
                        DashboardRange.tooltipLabel(start, end, bucket, chartZone), 0, 0, untracked(start, end),
                        futureFrom(start, end), hasData[i]));
            }
            final SeriesValues values = new SeriesValues(bars, coins, count, duration, last, hasData);
            seriesValues.put(id, values);
            return values;
        }

        /**
         * The bucket grid all line charts of this view share: from the range start (all time: the first tracked
         * interval or point, at most {@link DashboardRange#MAX_ALL_WEEKS} weeks back) to the end of the range. Null
         * on all time when nothing was ever tracked or recorded.
         */
        private @Nullable List<Long> sharedGrid() {
            if (grid != null) {
                return grid;
            }
            final SeriesBucket bucket = Objects.requireNonNull(load.range.bucket());
            ZoneId zone = load.zone;
            long first = Long.MAX_VALUE;
            for (CompletableFuture<SeriesResponse> future : load.series.values()) {
                final SeriesResponse response = future.join();
                zone = zoneOf(response);
                if (response.points() != null) {
                    for (SeriesPoint point : response.points()) {
                        if (point.bucketStart() != null) {
                            first = Math.min(first, point.bucketStart());
                        }
                    }
                }
            }
            chartZone = zone;
            final Long from = load.scope.from();
            final long gridFrom;
            if (from != null) {
                gridFrom = from;
            } else {
                for (long[] interval : intervals) {
                    first = Math.min(first, interval[0]);
                }
                if (first == Long.MAX_VALUE) {
                    return null;
                }
                final long earliest = DashboardRange.bucketStart(Instant.ofEpochMilli(load.now).atZone(zone),
                        SeriesBucket.WEEK).minusWeeks(DashboardRange.MAX_ALL_WEEKS - 1L).toInstant().toEpochMilli();
                gridFrom = Math.max(first, earliest);
            }
            grid = DashboardRange.grid(gridFrom, gridEnd(bucket, zone), bucket, zone);
            return grid;
        }

        private ZoneId zoneOf(SeriesResponse response) {
            if (response.timeZone() == null) {
                return load.zone;
            }
            try {
                final ZoneId zone = ZoneId.of(response.timeZone());
                if (!zone.equals(load.zone)) {
                    zoneFallback = true;
                }
                return zone;
            } catch (DateTimeException e) {
                return load.zone;
            }
        }

        /** The bucket containing {@code time}, or -1. */
        private static int indexOf(List<Long> grid, long time) {
            for (int i = 0; i + 1 < grid.size(); i++) {
                if (time >= grid.get(i) && time < grid.get(i + 1)) {
                    return i;
                }
            }
            return -1;
        }

        /** End of the chart grid: the end of the range's last bucket (from - to), else the range's own grid end. */
        private long gridEnd(SeriesBucket bucket, ZoneId zone) {
            final Long to = load.scope.to();
            return to != null ? DashboardRange.bucketEnd(to - 1, bucket, zone) : load.range.gridEnd(load.now, zone);
        }

        /**
         * {@code [from, to)} fractions of the past part of the bucket that no tracked interval covers. Coverage is
         * clipped to the range, so where the first or last bucket sticks out of a custom range it is "not tracked"
         * too (nothing there is counted), like the part of All time's first week before the first event.
         */
        private float[] untracked(long start, long end) {
            final long past = Math.min(end, load.now);
            if (past <= start) {
                return new float[0];
            }
            final List<Float> spans = new ArrayList<>();
            long cursor = start;
            for (long[] interval : intervals) {
                if (interval[1] <= cursor) {
                    continue;
                }
                if (interval[0] >= past) {
                    break;
                }
                if (interval[0] > cursor) {
                    spans.add(fraction(cursor, start, end));
                    spans.add(fraction(interval[0], start, end));
                }
                cursor = Math.max(cursor, interval[1]);
            }
            if (cursor < past) {
                spans.add(fraction(cursor, start, end));
                spans.add(fraction(past, start, end));
            }
            final float[] out = new float[spans.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = spans.get(i);
            }
            return out;
        }

        private float futureFrom(long start, long end) {
            return fraction(Math.min(end, Math.max(start, load.now)), start, end);
        }

        private static float fraction(long time, long start, long end) {
            return end <= start ? 0f : Math.max(0f, Math.min(1f, (time - start) / (float) (end - start)));
        }

        @Override
        public boolean coopTotal() {
            return QueryParams.MEMBER_ALL.equals(load.scope.member());
        }

        @Override
        public long trackedMs() {
            return trackedMs;
        }

        @Override
        public long rangeMs() {
            final Long from = load.scope.from();
            final Long to = load.scope.to();
            return from == null ? -1 : Math.max(0, Math.min(load.now, to == null ? Long.MAX_VALUE : to) - from);
        }

        @Override
        public @Nullable SnapshotDto latest(@NotNull String type) {
            final CompletableFuture<LatestResponse> future = load.latest.get(type);
            if (future == null || future.join().snapshots() == null) {
                return null;
            }
            SnapshotDto newest = null;
            for (SnapshotDto snapshot : future.join().snapshots()) {
                if (newest == null || (snapshot.occurredAt() != null && newest.occurredAt() != null
                        && snapshot.occurredAt() > newest.occurredAt())) {
                    newest = snapshot;
                }
            }
            return newest;
        }

        @Override
        public @Nullable BeforeBi beforeBi() {
            return beforeBi;
        }

        @Override
        public @Nullable String chartNote(@NotNull List<String> types) {
            return importsInRange.stream().anyMatch(event -> types.contains(event.type()))
                    ? "Data imported from before BI is left out here and shown as \"Before BI\" on All time." : null;
        }

        @Override
        public @NotNull String pageNote() {
            final String fallback = zoneFallback
                    ? " (the backend did not accept " + load.zone.getId() + ")" : "";
            return "Hatched: not tracked (BI off or not on SkyBlock). Times in " + chartZone.getId() + fallback + ".";
        }
    }

    /** Largest coins first, then most events. */
    static final Comparator<StatRow> BY_COINS = Comparator
            .comparingDouble((StatRow row) -> -Math.abs(row.coins() == null ? 0 : row.coins()))
            .thenComparingLong(row -> -(row.count() == null ? 0 : row.count()));

    // ------------------------------------------------------------------ local view

    /** The "this session" view from {@link BiSessionCache}: local totals only, never the backend. */
    static final class LocalView implements DataView {
        private final BiSessionCache cache;

        LocalView(BiSessionCache cache) {
            this.cache = cache;
        }

        @Override
        public boolean local() {
            return true;
        }

        @Override
        public @NotNull StatRow total(@NotNull String type) {
            return row(type, cache.total(type));
        }

        @Override
        public @NotNull Map<String, StatRow> totalsByType() {
            final Map<String, StatRow> out = new LinkedHashMap<>();
            cache.totalsByType("").forEach((type, totals) -> out.put(type, row(type, totals)));
            return out;
        }

        @Override
        public @NotNull List<StatRow> breakdown(@NotNull String type) {
            final List<StatRow> rows = new ArrayList<>();
            cache.byKey(type).forEach((key, totals) -> rows.add(row(key.isEmpty() ? null : key, totals)));
            rows.sort(BY_COINS);
            return rows;
        }

        private static StatRow row(@Nullable String group, BiSessionCache.Totals totals) {
            // the cache keeps only the net coins per key
            return new StatRow(group, totals.count(), totals.amount(), totals.coins(), totals.durationMs(),
                    Math.max(0, totals.coins()), Math.min(0, totals.coins()));
        }

        @Override
        public @Nullable List<Bar> chart(@NotNull List<String> types, @NotNull ValueFormat format, boolean diverging) {
            return null;
        }

        @Override
        public @Nullable SeriesValues series(@NotNull String id) {
            return null;
        }

        @Override
        public long trackedMs() {
            return -1;
        }

        @Override
        public long rangeMs() {
            return Math.max(0, System.currentTimeMillis() - cache.startedAt());
        }

        @Override
        public @Nullable SnapshotDto latest(@NotNull String type) {
            final Map<String, BiSessionCache.Totals> byKey = cache.byKey(type);
            if (byKey.isEmpty()) {
                return null;
            }
            final BiSessionCache.Totals any = byKey.values().iterator().next();
            return new SnapshotDto(null, null, any.amount(), null, null);
        }

        @Override
        public @Nullable BeforeBi beforeBi() {
            return null;
        }

        @Override
        public @Nullable String chartNote(@NotNull List<String> types) {
            return null;
        }

        @Override
        public @Nullable String pageNote() {
            return null;
        }
    }
}
