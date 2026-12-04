package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Breakdown;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Heading;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Line;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.LineChart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Pair;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.BreakdownQuery;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.EventsQuery;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.Needs;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.SeriesQuery;
import de.vantrex.skysens.client.features.bi.dashboard.DataView.SeriesValues;
import de.vantrex.skysens.client.skyblock.diana.DianaDropCatalog;
import de.vantrex.skysens.client.skyblock.diana.MythologicalMob;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Trackers tab: graphs per tracker and key (slayer boss, dungeon floor, Diana mob, fishing catch, reward
 * chest). Generic: a {@link Tracker} names the run event type and how its profit and drops are found, the tab
 * builds the same graphs for each. Which tracker and key is shown is chosen with chips; the choice lives here (like the screen's last tab) and a
 * change bumps {@link #version()}, so the screen loads again.
 */
final class TrackersTab {

    /** Keys offered as chips, by number of runs. */
    private static final int MAX_KEYS = 8;
    /** Run and drop events read for the "since" columns (newest first, paged); older ones show as "N+". */
    static final int MAX_EVENTS = 10_000;
    /** Items in the drops table. */
    private static final int MAX_ITEMS = 12;

    private static final String RUNS = "tracker.runs";
    private static final String PROFIT = "tracker.profit";
    private static final String DROPS = "tracker.drops";
    private static final String ITEMS = "tracker.items";
    private static final String RUN_EVENTS = "tracker.runEvents";
    private static final String DROP_EVENTS = "tracker.dropEvents";

    /**
     * One tracker. {@code runType}: one event per run, {@code key} = what is chosen with the chips. {@code keyAttr}:
     * the attribute on {@code profit.gain} and {@code drop.item} naming the key (per-key profit and drops), or null.
     * {@code activity}: without {@code keyAttr}, the activity whose profit and drops belong to the whole tracker
     * ({@code profit.gain} key, {@code drop.item} attribute {@code activity}), or null. Without both, the profit is
     * the run events' own coins (reward chests).
     */
    enum Tracker {
        SLAYER("Slayer", EventTypes.SLAYER_BOSS, "Boss", "bosses", AttributeKeys.SLAYER_BOSS, null),
        DUNGEONS("Dungeons", EventTypes.DUNGEON_RUN, "Floor", "runs", null, null),
        DIANA("Diana", EventTypes.DIANA_MOB, "Mob", "mobs", null, "Diana"),
        FISHING("Fishing", EventTypes.FISHING_CATCH, "Catch", "catches", null, "Fishing"),
        GHOSTS("Ghosts", EventTypes.GHOST_KILL, "Mob", "kills", null, "Ghosts"),
        PESTS("Pests", EventTypes.GARDEN_PEST, "Pest", "kills", null, "Pests"),
        CROP_FEVER("Crop Fever", EventTypes.GARDEN_CROP_FEVER, "Crop", "fevers", null, "Crop Fever"),
        VISITORS("Visitors", EventTypes.GARDEN_VISITOR_ACCEPTED, "Visitor", "offers", null, null),
        FOSSIL_EXCAVATOR("Fossil Excavator", EventTypes.FOSSIL_EXCAVATION, "Run", "excavations", null, "Fossil Excavator"),
        CHESTS("Reward chests", EventTypes.DROP_CHEST, "Chest", "chests", null, null);

        final String title;
        final String runType;
        final String keyLabel;
        final String runWord;
        final @Nullable String keyAttr;
        final @Nullable String activity;

        Tracker(String title, String runType, String keyLabel, String runWord, @Nullable String keyAttr,
                @Nullable String activity) {
            this.title = title;
            this.runType = runType;
            this.keyLabel = keyLabel;
            this.runWord = runWord;
            this.keyAttr = keyAttr;
            this.activity = activity;
        }

        /** The {@code attr} filter of this tracker's drops for {@code key}, or null when drops aren't attributed. */
        @Nullable String dropAttr(String key) {
            if (keyAttr != null) {
                return keyAttr + ":" + key;
            }
            return activity != null ? AttributeKeys.ACTIVITY + ":" + activity : null;
        }
    }

    private static Tracker tracker = Tracker.SLAYER;
    private static final Map<Tracker, String> keys = new EnumMap<>(Tracker.class);
    private static int version;

    private TrackersTab() {
    }

    /** Changes when another tracker or key is picked; the screen loads again then. */
    static int version() {
        return version;
    }

    private static void select(Tracker t, @Nullable String key) {
        tracker = t;
        if (key != null) {
            keys.put(t, key);
        }
        version++;
    }

    static Needs needs() {
        final Tracker t = tracker;
        final String key = keys.get(t);
        final List<SeriesQuery> series = new ArrayList<>();
        final List<BreakdownQuery> breakdowns = new ArrayList<>();
        final List<EventsQuery> events = new ArrayList<>();
        events.add(new EventsQuery(RUN_EVENTS, t.runType, null, MAX_EVENTS));
        if (key != null) {
            series.add(new SeriesQuery(RUNS, t.runType, key, false));
            if (t.keyAttr != null) {
                series.add(new SeriesQuery(PROFIT, EventTypes.PROFIT_GAIN, null, t.dropAttr(key), false));
            } else if (t.activity != null) {
                series.add(new SeriesQuery(PROFIT, EventTypes.PROFIT_GAIN, t.activity, false));
            }
            final String dropAttr = t.dropAttr(key);
            if (dropAttr != null) {
                series.add(new SeriesQuery(DROPS, EventTypes.DROP_ITEM, null, dropAttr, false));
                breakdowns.add(new BreakdownQuery(ITEMS, EventTypes.DROP_ITEM, dropAttr));
                events.add(new EventsQuery(DROP_EVENTS, EventTypes.DROP_ITEM, dropAttr, MAX_EVENTS));
            }
        }
        return new Needs(List.of(t.runType), List.of(), List.of(), series, breakdowns, events);
    }

    static void build(DataView view, DashboardRange range, List<Block> out) {
        final Tracker t = tracker;
        final List<Chip> trackerChips = new ArrayList<>();
        for (Tracker each : Tracker.values()) {
            trackerChips.add(new Chip(each.title, each == t, () -> select(each, null)));
        }
        out.add(new Chips("Tracker", trackerChips));

        final List<StatRow> byKey = new ArrayList<>(view.breakdown(t.runType));
        byKey.removeIf(row -> row.group() == null || DashboardTabs.count(row) <= 0);
        byKey.sort((a, b) -> Long.compare(DashboardTabs.count(b), DashboardTabs.count(a)));
        if (byKey.isEmpty()) {
            out.add(new Note("No " + t.title.toLowerCase(Locale.ROOT) + " in this range",
                    "Nothing of this tracker was recorded" + (view.local() ? " this session." : " in this range.")
                            + " Pick another tracker or a longer range.", NoteKind.INFO));
            return;
        }
        String key = keys.get(t);
        StatRow row = null;
        for (StatRow candidate : byKey) {
            if (candidate.group().equals(key)) {
                row = candidate;
            }
        }
        if (row == null) {
            // the first time (or the key has no runs in this range): the key with the most runs
            row = byKey.getFirst();
            if (!view.local()) {
                select(t, row.group());
                return; // the screen loads the key's graphs
            }
            key = row.group();
        }
        final String selected = key == null ? row.group() : key;
        final List<Chip> keyChips = new ArrayList<>();
        for (StatRow candidate : byKey.subList(0, Math.min(MAX_KEYS, byKey.size()))) {
            final String k = candidate.group();
            keyChips.add(new Chip(DashboardTabs.pretty(k), k.equals(selected), () -> select(t, k)));
        }
        out.add(new Chips(t.keyLabel, keyChips));

        if (view.local()) {
            out.add(DashboardTabs.table(t.title + " this session", List.of(t.keyLabel, "Runs", "Coins"), byKey, 20,
                    r -> List.of(DashboardTabs.pretty(r.group()), Format.count(DashboardTabs.count(r)),
                            Format.signedCoins(DashboardTabs.coins(r))), "Nothing yet"));
            return;
        }
        buildKey(view, range, t, selected, row, out);
    }

    private static void buildKey(DataView view, DashboardRange range, Tracker t, String key, StatRow row,
                                 List<Block> out) {
        final String name = DashboardTabs.pretty(key);
        final long runs = DashboardTabs.count(row);
        final SeriesValues runSeries = view.series(RUNS);
        final SeriesValues profitSeries = view.series(PROFIT);
        final SeriesValues dropSeries = view.series(DROPS);
        // profit: the attributed profit.gain, else the run events' own coins (reward chests)
        final boolean ownCoins = t.keyAttr == null && t.activity == null;
        final SeriesValues profitSource = ownCoins ? runSeries : profitSeries;
        final double profit = profitSource == null ? 0 : sum(profitSource.coins());
        final boolean hasProfit = profitSource != null && (ownCoins ? DashboardTabs.coins(row) != 0 : profit != 0);
        final long dropCount = dropSeries == null ? 0 : Math.round(sum(dropSeries.count()));
        final long duration = DashboardTabs.dur(row);

        final List<Kpi> kpis = new ArrayList<>();
        kpis.add(new Kpi(capital(t.runWord), Format.count(runs), name));
        if (hasProfit) {
            kpis.add(new Kpi("Profit", Format.signedCoins(profit), t.activity != null && t.keyAttr == null
                    ? "all of " + t.activity : null));
            if (t.activity == null || t.keyAttr != null) {
                kpis.add(new Kpi("Profit / " + singular(t.runWord), runs > 0 ? Format.signedCoins(profit / runs) : "-",
                        null));
            }
        }
        if (duration > 0) {
            kpis.add(new Kpi("Average time", Format.duration(duration / Math.max(1, runs)),
                    "per " + singular(t.runWord)));
        }
        if (dropSeries != null) {
            kpis.add(new Kpi("Drops", Format.count(dropCount), Format.compact(sum(dropSeries.coins())) + " value"));
        }
        out.add(new Heading("Overview"));
        out.add(new KpiRow(kpis));

        if (runSeries == null) {
            out.add(new Note("Graphs", "Nothing tracked yet.", NoteKind.INFO));
            return;
        }
        final String bucket = DashboardTabs.bucketName(range);
        final String note = view.chartNote(List.of());

        // activity over time: how many, and the profit per bucket when it belongs to the whole activity
        out.add(new Heading(capital(t.runWord) + " per " + bucket));
        final Chart runsChart = barChart(capital(t.runWord) + " per " + bucket + " (" + name + ")", runSeries,
                runSeries.count(), ValueFormat.COUNT, note);
        if (hasProfit && !(t.activity == null || t.keyAttr != null)) {
            out.add(new Pair(runsChart, new LineChart(t.activity + " profit per " + bucket, profitSource.grid(),
                    List.of(new Line("Profit", Theme.ACCENT, shown(profitSource.coins(), profitSource))),
                    ValueFormat.COINS, true, "No profit", null)));
        } else {
            out.add(runsChart);
        }

        // rates: what one run (or 100 runs) is worth
        final List<Block> rates = new ArrayList<>();
        if (hasProfit && (t.activity == null || t.keyAttr != null)) {
            rates.add(new LineChart("Profit per " + singular(t.runWord), runSeries.grid(), List.of(new Line("Profit",
                    Theme.ACCENT, ratio(profitSource.coins(), runSeries.count(), 1, runSeries))), ValueFormat.COINS,
                    true, "No " + t.runWord, null));
        }
        if (duration > 0) {
            rates.add(new LineChart("Average time per " + singular(t.runWord), runSeries.grid(), List.of(new Line(
                    "Time", BlockRenderer.PALETTE[2], ratio(runSeries.duration(), runSeries.count(), 1, runSeries))),
                    ValueFormat.DURATION, false, "No " + t.runWord, null));
        }
        if (dropSeries != null) {
            final String scope = t.keyAttr == null ? " (all " + t.activity + " drops)" : "";
            rates.add(new LineChart("Drops per 100 " + t.runWord + scope, runSeries.grid(),
                    List.of(new Line("Drops / 100", BlockRenderer.PALETTE[1],
                    ratio(dropSeries.count(), runSeries.count(), 100, runSeries))), ValueFormat.DECIMAL, true,
                    "No " + t.runWord, null));
        }
        if (!rates.isEmpty()) {
            out.add(new Heading("Rates"));
            for (int i = 0; i < rates.size(); i += 2) {
                out.add(i + 1 < rates.size() ? new Pair(rates.get(i), rates.get(i + 1)) : rates.get(i));
            }
        }

        if (t == Tracker.DIANA) {
            final Table mobs = mobsTable(view, range);
            if (mobs != null) {
                out.add(new Heading("Mobs"));
                out.add(mobs);
            }
        }

        if (dropSeries != null) {
            out.add(new Heading("Drops and loot"));
            out.add(barChart("Drop value per " + bucket, dropSeries, dropSeries.coins(), ValueFormat.COINS, null));
            out.add(new Pair(itemsTable(view, t, key, runs), new Breakdown("Drop value by item",
                    DashboardTabs.slices(view.breakdown(ITEMS), DashboardTabs::coins,
                            r -> Format.count(Math.round(DashboardTabs.amount(r))) + " dropped"),
                    ValueFormat.COINS, "No drops")));
        } else {
            out.add(new Heading(capital(t.runWord) + " by " + t.keyLabel.toLowerCase(Locale.ROOT)));
            out.add(sinceKeysTable(view, t));
        }
        if (view.eventsTruncated(RUN_EVENTS) || view.eventsTruncated(DROP_EVENTS)) {
            out.add(new Note("Since", "Only the newest " + Format.count(MAX_EVENTS) + " events of this range are read"
                    + " for \"since\"; \"N+\" means the last drop is older than those. Pick a shorter range for exact"
                    + " counts.", NoteKind.INFO));
        }
    }

    /**
     * The tracker's drops for the key: how often, the value, "1 in N" runs over the range and the runs since the
     * newest drop of the item (from the newest page of run and drop events).
     */
    private static Table itemsTable(DataView view, Tracker t, String key, long runs) {
        final List<EventDto> runEvents = runsOf(view, t, key);
        final boolean runsCut = view.eventsTruncated(RUN_EVENTS);
        final List<EventDto> drops = view.events(DROP_EVENTS);
        final List<StatRow> items = view.breakdown(ITEMS);
        final List<Row> rows = new ArrayList<>();
        for (StatRow item : items) {
            if (rows.size() >= MAX_ITEMS) {
                rows.add(new Row(List.of("+" + (items.size() - MAX_ITEMS) + " more"), -2f));
                break;
            }
            final long count = DashboardTabs.count(item);
            rows.add(new Row(List.of(DashboardTabs.pretty(item.group()),
                    Format.count(Math.round(DashboardTabs.amount(item))),
                    Format.compact(DashboardTabs.coins(item)),
                    count > 0 && runs > 0 && t.keyAttr != null ? "1 in " + Format.compact(runs / (double) count) : "-",
                    since(newest(drops, item.group()), runEvents, runsCut)), -1f));
        }
        // drops found by activity belong to the whole tracker, and "since" then counts the runs of every key
        final String title = t.keyAttr != null ? DashboardTabs.pretty(key) : "all " + t.activity;
        return new Table("Drops (" + title + ")", List.of("Item", "Count", "Value", "Rate",
                capital(t.runWord) + " since"), rows, "No drops");
    }

    /**
     * Diana: one row per mob type of the range, most common first: count, share of all mobs, mobs per day over the
     * range and per hour of tracked time, and for the rare mobs the drops that come from them (Chimera per Inquisitor,
     * ...) and "1 in N" mobs. Columns nobody has data for are left out.
     */
    private static @Nullable Table mobsTable(DataView view, DashboardRange range) {
        final List<StatRow> mobs = new ArrayList<>(view.breakdown(Tracker.DIANA.runType));
        mobs.removeIf(row -> row.group() == null || DashboardTabs.count(row) <= 0);
        if (mobs.isEmpty()) {
            return null;
        }
        mobs.sort((a, b) -> Long.compare(DashboardTabs.count(b), DashboardTabs.count(a)));
        final long total = mobs.stream().mapToLong(DashboardTabs::count).sum();
        final long rangeMs = view.rangeMs() > 0 ? view.rangeMs() : view.trackedMs();
        final long trackedMs = view.trackedMs();
        final boolean perDay = rangeMs >= 3_600_000L;
        final boolean perHour = trackedMs >= 60_000L;

        // drops that come from one mob type (the catalog), per mob and item: every item gets its own rate
        final Map<String, Map<String, Long>> dropsByMob = new java.util.HashMap<>();
        for (StatRow item : view.breakdown(ITEMS)) {
            if (item.group() == null) {
                continue;
            }
            final DianaDropCatalog.Entry entry = DianaDropCatalog.find(item.group());
            if (entry != null && entry.source().mob() != null) {
                dropsByMob.computeIfAbsent(entry.source().mob().name(), k -> new java.util.TreeMap<>())
                        .merge(entry.displayName(), Math.round(DashboardTabs.amount(item)), Long::sum);
            }
        }
        final boolean hasDrops = mobs.stream().anyMatch(r -> dropsByMob.containsKey(r.group()));

        final List<String> headers = new ArrayList<>(List.of("Mob", "Count", "Share"));
        if (perDay) {
            headers.add("Per day");
        }
        if (perHour) {
            headers.add("Per hour");
        }
        if (hasDrops) {
            headers.add("Drops");
            headers.add("Drop rate");
        }
        final List<Row> rows = new ArrayList<>();
        for (StatRow r : mobs) {
            final long n = DashboardTabs.count(r);
            final List<String> cells = new ArrayList<>();
            final MythologicalMob mob = enumMob(r.group());
            cells.add(mob != null ? mob.getDisplayName() : DashboardTabs.pretty(r.group()));
            cells.add(Format.count(n));
            cells.add(Format.percent(n / (double) total));
            if (perDay) {
                cells.add(Format.compact(n / (rangeMs / 86_400_000.0)));
            }
            if (perHour) {
                cells.add(Format.compact(n / (trackedMs / 3_600_000.0)));
            }
            final Map<String, Long> items = dropsByMob.getOrDefault(r.group(), Map.of());
            if (hasDrops) {
                // one item: on the mob's row; several: one sub-row each, never a combined rate
                final boolean single = items.size() == 1;
                cells.add(single ? Format.count(items.values().iterator().next()) : "-");
                cells.add(single ? dropRate(n, items.values().iterator().next()) : "-");
            }
            rows.add(new Row(cells, (float) (n / (double) total)));
            if (items.size() > 1) {
                for (Map.Entry<String, Long> item : items.entrySet()) {
                    final List<String> sub = new ArrayList<>();
                    sub.add("  " + item.getKey());
                    for (int i = 1; i < headers.size() - 2; i++) {
                        sub.add("");
                    }
                    sub.add(Format.count(item.getValue()));
                    sub.add(dropRate(n, item.getValue()));
                    rows.add(new Row(sub, -1f));
                }
            }
        }
        return new Table("Mobs by type (" + Format.count(total) + " total)", headers, rows, "No mobs");
    }

    private static String dropRate(long mobs, long drops) {
        return drops <= 0 ? "-" : "1 in " + Format.compact(mobs / (double) drops);
    }

    private static @Nullable MythologicalMob enumMob(String name) {
        try {
            return MythologicalMob.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** For trackers without attributed drops: per key, the runs of any key since its newest run (Diana: mobs since). */
    private static Table sinceKeysTable(DataView view, Tracker t) {
        final List<EventDto> runEvents = view.events(RUN_EVENTS);
        final boolean cut = view.eventsTruncated(RUN_EVENTS);
        final List<StatRow> byKey = new ArrayList<>(view.breakdown(t.runType));
        byKey.sort((a, b) -> Long.compare(DashboardTabs.count(a), DashboardTabs.count(b)));
        final long total = byKey.stream().mapToLong(DashboardTabs::count).sum();
        final List<Row> rows = new ArrayList<>();
        for (StatRow r : byKey) {
            if (r.group() == null) {
                continue;
            }
            final long n = DashboardTabs.count(r);
            rows.add(new Row(List.of(DashboardTabs.pretty(r.group()), Format.count(n),
                    n > 0 ? "1 in " + Format.compact(total / (double) n) : "-",
                    since(newest(runEvents, r.group()), runEvents, cut)), -1f));
        }
        return new Table(t.title + ": rarest first", List.of(t.keyLabel, capital(t.runWord), "Share",
                capital(t.runWord) + " since"), rows, "Nothing recorded");
    }

    /** The run events of the key (all keys for a tracker whose drops belong to the whole activity), newest first. */
    private static List<EventDto> runsOf(DataView view, Tracker t, String key) {
        final List<EventDto> out = new ArrayList<>();
        for (EventDto event : view.events(RUN_EVENTS)) {
            if (t.keyAttr == null || key.equals(event.key())) {
                out.add(event);
            }
        }
        return out;
    }

    /** When the newest event of {@code key} happened, or null if it is not in the loaded page. */
    private static @Nullable Long newest(List<EventDto> events, @Nullable String key) {
        for (EventDto event : events) {
            if (event.occurredAt() != null && key != null && key.equals(event.key())) {
                return event.occurredAt();
            }
        }
        return null;
    }

    /**
     * Runs after {@code at} among the loaded runs ({@code N+} when the page was cut off and all of them are newer;
     * "-" when the drop is older than the loaded events or unknown).
     */
    private static String since(@Nullable Long at, List<EventDto> runs, boolean cut) {
        if (at == null) {
            return "-";
        }
        long n = 0;
        boolean older = false;
        for (EventDto run : runs) {
            if (run.occurredAt() == null) {
                continue;
            }
            if (run.occurredAt() > at) {
                n++;
            } else {
                older = true;
            }
        }
        return cut && !older ? Format.count(n) + "+" : Format.count(n);
    }

    /** A bar chart of one value per bucket of a series' grid. */
    private static Chart barChart(String title, SeriesValues series, double[] values, ValueFormat format,
                                  @Nullable String note) {
        final List<Bar> bars = new ArrayList<>();
        for (int i = 0; i < series.grid().size(); i++) {
            final Bar grid = series.grid().get(i);
            final double v = i < values.length ? values[i] : 0;
            bars.add(new Bar(grid.start(), grid.end(), grid.label(), grid.tooltipLabel(), Math.max(0, v),
                    Math.max(0, -v), grid.untracked(), grid.future(), series.hasData()[i]));
        }
        return new Chart(title, bars, format, false, "In", "Out", note);
    }

    /** {@code factor * a / b} per bucket where {@code b > 0}, else a gap. */
    private static double[] ratio(double[] a, double[] b, double factor, SeriesValues grid) {
        final double[] out = new double[b.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = b[i] > 0 && grid.grid().get(i).future() > 0f ? factor * a[i] / b[i] : Double.NaN;
        }
        return out;
    }

    /** The values of tracked, past buckets; gaps elsewhere. */
    private static double[] shown(double[] values, SeriesValues series) {
        final double[] out = new double[values.length];
        for (int i = 0; i < out.length; i++) {
            final Bar bar = series.grid().get(i);
            out[i] = bar.future() > 0f && (bar.trackedShare() > 0f || series.hasData()[i]) ? values[i] : Double.NaN;
        }
        return out;
    }

    private static double sum(double[] values) {
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return sum;
    }

    private static String capital(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    private static String singular(String word) {
        return switch (word) {
            case "bosses" -> "boss";
            case "runs" -> "run";
            case "mobs" -> "mob";
            case "chests" -> "chest";
            default -> word;
        };
    }
}
