package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Breakdown;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Line;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.LineChart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Pair;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Slice;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.Needs;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardData.SeriesQuery;
import de.vantrex.skysens.client.features.bi.dashboard.DataView.SeriesValues;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/** The dashboard's tabs: what each one loads ({@link Needs}) and the blocks it shows for a {@link DataView}. */
enum DashboardTabs {

    OVERVIEW("Overview", "Profit, rates and time at a glance") {
        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.PROFIT_GAIN, EventTypes.DROP_ITEM),
                    List.of(EventTypes.PROFIT_GAIN, EventTypes.TIME_ACTIVE), List.of());
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final StatRow active = view.total(EventTypes.TIME_ACTIVE);
            final double profit = coins(view.total(EventTypes.PROFIT_GAIN));
            final DataView.BeforeBi before = view.beforeBi();
            final List<Kpi> kpis = new ArrayList<>();
            kpis.add(before != null && before.profit() != 0
                    ? new Kpi("Profit", Format.signedCoins(profit + before.profit()),
                    "incl. " + Format.compact(before.profit()) + " before BI")
                    : new Kpi("Profit", Format.signedCoins(profit), range.local() ? "this session" : null));
            kpis.add(perHour("Profit / hour", profit, active));
            kpis.add(new Kpi("Active time", Format.duration(dur(active)), "not AFK"));
            kpis.add(trackedKpi(view));
            out.add(new KpiRow(kpis));
            chart(view, range, "Profit", List.of(EventTypes.PROFIT_GAIN), ValueFormat.COINS, false, out);
            profitLines(view, out);
            out.add(new Pair(activityBreakdown(view), dropBreakdown(view)));
            out.add(new Pair(activityTable(view, before), dropTable(view, 8)));
            beforeBiNote(before, out);
        }
    },

    DROPS("Drops & Profit", "Profit by activity, rare drops and reward chests") {
        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.PROFIT_GAIN, EventTypes.DROP_ITEM, EventTypes.DROP_CHEST),
                    List.of(EventTypes.PROFIT_GAIN, EventTypes.DROP_ITEM), List.of());
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final StatRow active = view.total(EventTypes.TIME_ACTIVE);
            final double profit = coins(view.total(EventTypes.PROFIT_GAIN));
            final StatRow drops = view.total(EventTypes.DROP_ITEM);
            final StatRow chests = view.total(EventTypes.DROP_CHEST);
            out.add(new KpiRow(List.of(
                    new Kpi("Profit", Format.signedCoins(profit), null),
                    perHour("Profit / hour", profit, active),
                    new Kpi("Rare drops", Format.count(Math.round(amount(drops))), Format.compact(coins(drops)) + " value"),
                    new Kpi("Reward chests", Format.count(Math.round(amount(chests))),
                            Format.signedCoins(coins(chests)) + " profit"))));
            chart(view, range, "Profit", List.of(EventTypes.PROFIT_GAIN), ValueFormat.COINS, false, out);
            chart(view, range, "Drop value", List.of(EventTypes.DROP_ITEM), ValueFormat.COINS, false, out);
            out.add(new Pair(dropBreakdown(view), new Breakdown("Reward chest profit by chest",
                    slices(view.breakdown(EventTypes.DROP_CHEST), DashboardTabs::coins,
                            row -> Format.count(Math.round(amount(row))) + " opened"),
                    ValueFormat.COINS, "No profitable chests")));
            out.add(new Pair(activityTable(view, view.beforeBi()), table("Reward chests",
                    List.of("Chest", "Opened", "Profit"), view.breakdown(EventTypes.DROP_CHEST), 10,
                    row -> List.of(pretty(row.group()), Format.count(Math.round(amount(row))),
                            Format.signedCoins(coins(row))), "No chests opened")));
            out.add(dropTable(view, 20));
            beforeBiNote(view.beforeBi(), out);
        }
    },

    TRADING("Trading", "Bazaar and Auction House coins in and out") {
        private static final List<String> SERIES = List.of(EventTypes.BAZAAR_ORDER_PLACED,
                EventTypes.BAZAAR_ORDER_CLAIMED, EventTypes.BAZAAR_INSTANT, EventTypes.BAZAAR_ORDER_CANCELLED,
                EventTypes.AH_SOLD, EventTypes.AH_BOUGHT, EventTypes.AH_BID, EventTypes.AH_BID_REFUNDED);

        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.BAZAAR_ORDER_CLAIMED, EventTypes.BAZAAR_ORDER_PLACED,
                    EventTypes.BAZAAR_INSTANT, EventTypes.AH_SOLD, EventTypes.AH_BOUGHT), SERIES, List.of());
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final double[] bazaar = flows(view, "bazaar.");
            final double[] ah = flows(view, "ah.");
            out.add(new KpiRow(List.of(
                    new Kpi("Bazaar in", Format.compact(bazaar[0]), "sales, refunds"),
                    new Kpi("Bazaar out", Format.compact(bazaar[1]), "orders, instant buys"),
                    new Kpi("AH in", Format.compact(ah[0]), "sold, refunds"),
                    new Kpi("AH out", Format.compact(ah[1]), "bought, bids"),
                    new Kpi("Net", Format.signedCoins(bazaar[0] + ah[0] - bazaar[1] - ah[1]), null))));
            chart(view, range, "Trading coins", SERIES, ValueFormat.COINS, true, out);
            out.add(new Pair(
                    table("Bazaar sales (claimed)", List.of("Item", "Units", "Coins"),
                            view.breakdown(EventTypes.BAZAAR_ORDER_CLAIMED), 10, DashboardTabs::unitsRow,
                            "No sell offers claimed"),
                    table("Bazaar orders placed", List.of("Item", "Units", "Coins"),
                            view.breakdown(EventTypes.BAZAAR_ORDER_PLACED), 10, DashboardTabs::unitsRow,
                            "No orders placed")));
            out.add(new Pair(
                    table("Auctions sold", List.of("Item", "Count", "Coins"), view.breakdown(EventTypes.AH_SOLD), 10,
                            DashboardTabs::unitsRow, "No auctions sold"),
                    table("Auctions bought", List.of("Item", "Count", "Coins"), view.breakdown(EventTypes.AH_BOUGHT),
                            10, DashboardTabs::unitsRow, "No auctions bought")));
            out.add(table("Bazaar instant buys and sells", List.of("Item", "Units", "Coins"),
                    view.breakdown(EventTypes.BAZAAR_INSTANT), 10, DashboardTabs::unitsRow, "No instant trades"));
        }
    },

    COINS("Coins", "Coins in and out of your purse by reason") {
        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.COINS_CHANGE), List.of(EventTypes.COINS_CHANGE),
                    List.of(EventTypes.COINS_PURSE),
                    List.of(new SeriesQuery(PURSE, EventTypes.COINS_PURSE, null, true)));
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final StatRow change = view.total(EventTypes.COINS_CHANGE);
            final SnapshotDto purse = view.latest(EventTypes.COINS_PURSE);
            out.add(new KpiRow(List.of(
                    new Kpi("Coins in", Format.compact(in(change)), null),
                    new Kpi("Coins out", Format.compact(out(change)), null),
                    new Kpi("Net", Format.signedCoins(coins(change)), null),
                    new Kpi("Purse", purse == null || purse.amount() == null ? "-" : Format.compact(purse.amount()),
                            range.ends() ? "last reading in the range" : "latest reading"))));
            chart(view, range, "Purse coins", List.of(EventTypes.COINS_CHANGE), ValueFormat.COINS, true, out);
            final SeriesValues purseSeries = view.series(PURSE);
            if (purseSeries != null) {
                out.add(new LineChart("Purse at the end of each " + bucketName(range), purseSeries.grid(),
                        List.of(new Line("Purse", Theme.ACCENT, pastOnly(purseSeries, purseSeries.last()))),
                        ValueFormat.COINS,
                        false, "No purse readings",
                        view.coopTotal() ? "Co-op total: the purses of the members who share, added up." : null));
            }
            final List<StatRow> reasons = view.breakdown(EventTypes.COINS_CHANGE);
            out.add(new Pair(
                    new Breakdown("Where coins come from", slices(reasons, DashboardTabs::in, row -> ""),
                            ValueFormat.COINS, "No coins in"),
                    new Breakdown("Where coins go", slices(reasons, DashboardTabs::out, row -> ""),
                            ValueFormat.COINS, "No coins out")));
            out.add(table("By reason", List.of("Reason", "In", "Out", "Net"), view.breakdown(EventTypes.COINS_CHANGE),
                    20, row -> List.of(pretty(row.group()), Format.compact(in(row)), Format.compact(out(row)),
                            Format.signedCoins(coins(row))), "No purse changes recorded"));
        }
    },

    NETWORTH("Networth", "What you own: coins, items and containers, and how it changes") {
        @Override
        Needs needs() {
            return Needs.none();
        }

        /** Not used: the screen loads this tab itself ({@link NetworthTab}). */
        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
        }
    },

    TIME("Time", "Active play time, tracked time and activities") {
        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.TIME_ACTIVE, EventTypes.ACTIVITY_SPAN), List.of(EventTypes.TIME_ACTIVE),
                    List.of());
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final StatRow active = view.total(EventTypes.TIME_ACTIVE);
            final long tracked = view.trackedMs();
            final StatRow activities = view.total(EventTypes.ACTIVITY_SPAN);
            out.add(new KpiRow(List.of(
                    new Kpi("Active time", Format.duration(dur(active)), "not AFK"),
                    trackedKpi(view),
                    new Kpi("Active share", tracked > 0 ? Format.percent(Math.min(1.0, dur(active) / (double) tracked))
                            : "-", "of tracked time"),
                    new Kpi("Activities", Format.count(count(activities)), Format.duration(dur(activities))))));
            chart(view, range, "Active time", List.of(EventTypes.TIME_ACTIVE), ValueFormat.DURATION, false, out);
            final long activeTotal = Math.max(1, dur(active));
            out.add(new Pair(
                    table("Active time by island", List.of("Island", "Time", "Share"),
                            sortByDuration(view.breakdown(EventTypes.TIME_ACTIVE)), 12,
                            row -> List.of(pretty(row.group()), Format.duration(dur(row)),
                                    Format.percent(dur(row) / (double) activeTotal)), "No active time recorded",
                            row -> dur(row) / (float) activeTotal),
                    table("Activities", List.of("Activity", "Count", "Time"),
                            sortByDuration(view.breakdown(EventTypes.ACTIVITY_SPAN)), 12,
                            row -> List.of(pretty(row.group()), Format.count(Math.round(amount(row))),
                                    Format.duration(dur(row))), "No activities recorded")));
        }
    },

    EXTRAS("Extras", "Slayer, dungeons, Diana, pets and everything else") {
        @Override
        Needs needs() {
            return new Needs(List.of(EventTypes.SLAYER_BOSS, EventTypes.DUNGEON_RUN, EventTypes.DIANA_MOB,
                    EventTypes.PLAYER_DEATH, EventTypes.PET_LEVELUP, EventTypes.MINING_EVENT), List.of(), List.of());
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            final StatRow treasure = view.total(EventTypes.DIANA_TREASURE);
            out.add(new KpiRow(List.of(
                    new Kpi("Slayer bosses", Format.count(count(view.total(EventTypes.SLAYER_BOSS))), null),
                    new Kpi("Dungeon runs", Format.count(count(view.total(EventTypes.DUNGEON_RUN))), null),
                    new Kpi("Diana burrows", Format.count(count(view.total(EventTypes.DIANA_BURROW))),
                            Format.compact(coins(treasure)) + " treasure"),
                    new Kpi("Deaths", Format.count(count(view.total(EventTypes.PLAYER_DEATH))), null))));
            out.add(new Pair(
                    table("Slayer bosses", List.of("Boss", "Kills", "Avg time"), view.breakdown(EventTypes.SLAYER_BOSS),
                            10, DashboardTabs::avgRow, "No bosses killed"),
                    table("Dungeon runs", List.of("Floor", "Runs", "Avg time"), view.breakdown(EventTypes.DUNGEON_RUN),
                            10, DashboardTabs::avgRow, "No runs finished")));
            out.add(new Pair(
                    table("Diana mobs", List.of("Mob", "Count"), view.breakdown(EventTypes.DIANA_MOB), 10,
                            DashboardTabs::countRow, "No Diana mobs"),
                    table("Deaths", List.of("Cause", "Count"), view.breakdown(EventTypes.PLAYER_DEATH), 10,
                            DashboardTabs::countRow, "No deaths")));
            out.add(new Pair(
                    table("Pet level-ups", List.of("Pet", "Level-ups"), view.breakdown(EventTypes.PET_LEVELUP), 10,
                            DashboardTabs::countRow, "No pet level-ups"),
                    table("Mining events", List.of("Event", "Count"), view.breakdown(EventTypes.MINING_EVENT), 10,
                            DashboardTabs::countRow, "No mining events")));
            final List<StatRow> other = new ArrayList<>();
            for (Map.Entry<String, StatRow> entry : view.totalsByType().entrySet()) {
                if (!SHOWN_ELSEWHERE.contains(entry.getKey()) && !entry.getKey().startsWith("bazaar.")
                        && !entry.getKey().startsWith("ah.") && !entry.getKey().startsWith("diana.")
                        && !entry.getKey().startsWith("session.")
                        && !entry.getKey().startsWith(EventTypes.NETWORTH_PREFIX)) {
                    final StatRow row = entry.getValue();
                    other.add(new StatRow(entry.getKey(), row.count(), row.amount(), row.coins(), row.durationMs(),
                            row.coinsIn(), row.coinsOut()));
                }
            }
            other.sort(DashboardData.BY_COINS);
            out.add(table("Other events", List.of("Type", "Events", "Amount", "Coins"), other, 20,
                    row -> List.of(row.group(), Format.count(count(row)), Format.compact(amount(row)),
                            Format.signedCoins(coins(row))), "No other events"));
        }
    },

    TRACKERS("Trackers", "Graphs per slayer boss, dungeon floor, Diana mob, fishing catch and reward chest") {
        @Override
        Needs needs() {
            return TrackersTab.needs();
        }

        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            TrackersTab.build(view, range, out);
        }
    },

    COOP("Co-op", "Co-op total and each member") {
        @Override
        Needs needs() {
            return Needs.none();
        }

        /** Only the local session view; the backend view is {@link CoopTab}. */
        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
            out.add(new Note("Co-op data comes from the backend",
                    "What your co-op members share is not in the local session view. Pick Today or a longer range "
                            + "and your co-op profile to see the co-op total and each member who shares.",
                    NoteKind.INFO));
        }
    },

    COLLECTIONS("Collections", "Collection tiers and crafted minions from the Hypixel API") {
        @Override
        Needs needs() {
            return Needs.none();
        }

        /** Not used: the screen loads this tab itself ({@link CollectionsTab}), also with BI off. */
        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
        }
    },

    PATCH_RADAR("Patch radar", "New SkyBlock alpha and patch notes, the items they name and their prices now") {
        @Override
        Needs needs() {
            return Needs.none();
        }

        /** Not used: the screen loads this tab itself ({@link PatchRadarTab}), also with BI off. */
        @Override
        void build(DataView view, DashboardRange range, List<Block> out) {
        }
    };

    /** Series id of the purse readings (Coins tab). */
    private static final String PURSE = "purse";
    /** A bucket needs this much active time for a profit per hour point (less is too noisy). */
    private static final long MIN_RATE_ACTIVE_MS = 5 * 60_000L;
    /** Breakdown parts before the rest is folded into "Other". */
    private static final int BREAKDOWN_PARTS = 6;

    private static final List<String> SHOWN_ELSEWHERE = List.of(EventTypes.PROFIT_GAIN, EventTypes.DROP_ITEM,
            EventTypes.DROP_CHEST, EventTypes.COINS_CHANGE, EventTypes.COINS_PURSE, EventTypes.TIME_ACTIVE,
            EventTypes.ACTIVITY_SPAN, EventTypes.SLAYER_BOSS, EventTypes.DUNGEON_RUN, EventTypes.PLAYER_DEATH,
            EventTypes.PET_LEVELUP, EventTypes.MINING_EVENT);

    /** Words {@link #pretty} keeps in capitals. */
    private static final Set<String> ACRONYMS = Set.of("ah", "npc", "bin", "xp", "mf", "rng");

    private final String title;
    private final String description;

    DashboardTabs(String title, String description) {
        this.title = title;
        this.description = description;
    }

    String title() {
        return title;
    }

    String description() {
        return description;
    }

    abstract Needs needs();

    abstract void build(DataView view, DashboardRange range, List<Block> out);

    /** The blocks of this tab, with the "local" note on top in the session view. */
    List<Block> blocks(DataView view, DashboardRange range) {
        final List<Block> out = new ArrayList<>();
        if (view.local()) {
            out.add(new Note("This session, local",
                    "Totals since you joined SkyBlock, counted on this PC whether BI is on or off. Not from the "
                            + "backend, so no charts and no history.", NoteKind.LOCAL));
        }
        build(view, range, out);
        Blocks.addFootnote(out, view.pageNote());
        return out;
    }

    // ------------------------------------------------------------------ shared pieces

    private static void chart(DataView view, DashboardRange range, String title, List<String> types,
                              ValueFormat format, boolean diverging, List<Block> out) {
        if (view.local()) {
            return;
        }
        final List<Bar> bars = view.chart(types, format, diverging);
        if (bars == null) {
            out.add(new Note(title + " per " + bucketName(range), "Nothing tracked yet.", NoteKind.INFO));
            return;
        }
        out.add(new Chart(title + " per " + bucketName(range), bars, format, diverging, "In", "Out",
                view.chartNote(types)));
    }

    /**
     * The two profit lines of the Overview: cumulative profit over the range, and profit per active hour of each
     * bucket. Buckets that were never tracked are gaps; the cumulative line goes on after a gap at the same level.
     */
    private static void profitLines(DataView view, List<Block> out) {
        final SeriesValues profit = view.series(EventTypes.PROFIT_GAIN);
        final SeriesValues active = view.series(EventTypes.TIME_ACTIVE);
        if (profit == null || active == null) {
            return;
        }
        final int n = profit.grid().size();
        final double[] cumulative = new double[n];
        final double[] rate = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) {
            final Bar bar = profit.grid().get(i);
            sum += profit.coins()[i];
            final boolean shown = bar.future() > 0f && (bar.trackedShare() > 0f || profit.hasData()[i]);
            cumulative[i] = shown ? sum : Double.NaN;
            final double activeMs = active.duration()[i];
            rate[i] = bar.future() > 0f && activeMs >= MIN_RATE_ACTIVE_MS
                    ? profit.coins()[i] / (activeMs / 3_600_000.0) : Double.NaN;
        }
        final String leftOut = view.chartNote(List.of(EventTypes.PROFIT_GAIN));
        out.add(new LineChart("Cumulative profit", profit.grid(),
                List.of(new Line("Profit", Theme.ACCENT, cumulative)), ValueFormat.COINS, true,
                "No profit recorded", null));
        out.add(new LineChart("Profit per active hour", profit.grid(),
                List.of(new Line("Profit / h", BlockRenderer.PALETTE[2], rate)), ValueFormat.COINS, true,
                "Not enough active time", "A point needs at least " + MIN_RATE_ACTIVE_MS / 60_000L
                + " minutes of active time in its bucket." + (leftOut == null ? "" : " " + leftOut)));
    }

    /** {@code values} with every bucket that lies wholly in the future blanked out. */
    private static double[] pastOnly(SeriesValues series, double[] values) {
        final double[] out = values.clone();
        for (int i = 0; i < out.length && i < series.grid().size(); i++) {
            if (series.grid().get(i).future() <= 0f) {
                out[i] = Double.NaN;
            }
        }
        return out;
    }

    /** Profit by activity as a breakdown; activities with a loss are left out of the bar and named below it. */
    private static Breakdown activityBreakdown(DataView view) {
        final List<StatRow> rows = view.breakdown(EventTypes.PROFIT_GAIN);
        final List<String> losses = new ArrayList<>();
        for (StatRow row : rows) {
            if (coins(row) < 0) {
                losses.add(pretty(row.group()) + " " + Format.signedCoins(coins(row)));
            }
        }
        return new Breakdown(losses.isEmpty() ? "Where profit comes from"
                : "Where profit comes from (losses: " + String.join(", ", losses) + ")",
                slices(rows, DashboardTabs::coins, row -> Format.count(count(row)) + " gains"), ValueFormat.COINS,
                "No profit recorded");
    }

    private static Breakdown dropBreakdown(DataView view) {
        return new Breakdown("Top drops by value", slices(view.breakdown(EventTypes.DROP_ITEM), DashboardTabs::coins,
                row -> Format.count(Math.round(amount(row))) + " dropped"), ValueFormat.COINS, "No rare drops");
    }

    /**
     * The positive {@code value}s of {@code rows}, largest first, the first {@link #BREAKDOWN_PARTS} by name and the
     * rest added up as "Other". {@code detail}: a tooltip line per row.
     */
    static List<Slice> slices(List<StatRow> rows, ToDoubleFunction<StatRow> value, Function<StatRow, String> detail) {
        final List<StatRow> positive = new ArrayList<>();
        for (StatRow row : rows) {
            if (value.applyAsDouble(row) > 0) {
                positive.add(row);
            }
        }
        positive.sort((a, b) -> Double.compare(value.applyAsDouble(b), value.applyAsDouble(a)));
        final List<Slice> out = new ArrayList<>();
        double other = 0;
        int folded = 0;
        for (StatRow row : positive) {
            if (out.size() < BREAKDOWN_PARTS) {
                out.add(new Slice(pretty(row.group()), value.applyAsDouble(row), detail.apply(row)));
            } else {
                other += value.applyAsDouble(row);
                folded++;
            }
        }
        if (folded > 0) {
            out.add(new Slice(BlockRenderer.OTHER, other, folded + " more"));
        }
        return out;
    }

    static String bucketName(DashboardRange range) {
        return range.bucket() == null ? "session" : range.bucket().name().toLowerCase(Locale.ROOT);
    }

    private static Kpi perHour(String label, double coins, StatRow active) {
        final long ms = dur(active);
        if (ms < 60_000L) {
            return new Kpi(label, "-", "needs active time");
        }
        return new Kpi(label, Format.signedCoins(coins / (ms / 3_600_000.0)), "per active hour");
    }

    private static Kpi trackedKpi(DataView view) {
        final long tracked = view.trackedMs();
        if (tracked < 0) {
            return new Kpi("Session length", Format.duration(view.rangeMs()), "local");
        }
        final long range = view.rangeMs();
        if (range <= 0) {
            return new Kpi("Tracked", Format.duration(tracked), "all time");
        }
        return new Kpi("Tracked", Format.percent(Math.min(1.0, tracked / (double) range)),
                Format.duration(tracked) + " of " + Format.duration(range));
    }

    private static Table activityTable(DataView view, @Nullable DataView.BeforeBi before) {
        final List<StatRow> rows = new ArrayList<>(view.breakdown(EventTypes.PROFIT_GAIN));
        if (before != null && before.profit() != 0) {
            rows.add(new StatRow("Before BI (imported)", 1L, 0.0, before.profit(), 0L, 0.0, 0.0));
        }
        final double total = Math.max(1, rows.stream().mapToDouble(r -> Math.max(0, coins(r))).sum());
        return table("Profit by activity", List.of("Activity", "Profit", "Share"), rows, 10,
                row -> List.of(pretty(row.group()), Format.signedCoins(coins(row)),
                        Format.percent(Math.max(0, coins(row)) / total)), "No profit recorded",
                row -> (float) (Math.max(0, coins(row)) / total));
    }

    private static Table dropTable(DataView view, int limit) {
        return table("Rare drops", List.of("Item", "Count", "Value"), view.breakdown(EventTypes.DROP_ITEM), limit,
                row -> List.of(pretty(row.group()), Format.count(Math.round(amount(row))),
                        Format.compact(coins(row))), "No rare drops");
    }

    private static void beforeBiNote(@Nullable DataView.BeforeBi before, List<Block> out) {
        if (before == null || before.isEmpty()) {
            return;
        }
        out.add(new Note("Before BI (imported)",
                Format.compact(before.profit()) + " profit" + (before.chests() > 0 ? " and " + before.chests()
                        + " reward chests (" + Format.signedCoins(before.chestCoins()) + ")" : "")
                        + " tracked by SkySens before BI was turned on. Counted in all-time totals; it has no time "
                        + "or profile, so it is not in the charts, the per-hour rates or a profile's view.",
                NoteKind.INFO));
    }

    private static List<String> unitsRow(StatRow row) {
        return List.of(pretty(row.group()), Format.compact(amount(row)), Format.signedCoins(coins(row)));
    }

    private static List<String> countRow(StatRow row) {
        return List.of(pretty(row.group()), Format.count(count(row)));
    }

    private static List<String> avgRow(StatRow row) {
        final long n = Math.max(1, count(row));
        return List.of(pretty(row.group()), Format.count(count(row)), dur(row) > 0 ? Format.duration(dur(row) / n) : "-");
    }

    private static List<StatRow> sortByDuration(List<StatRow> rows) {
        final List<StatRow> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> Long.compare(dur(b), dur(a)));
        return sorted;
    }

    static Table table(String title, List<String> headers, List<StatRow> rows, int limit,
                               Function<StatRow, List<String>> cells, String empty) {
        return table(title, headers, rows, limit, cells, empty, row -> -1f);
    }

    static Table table(String title, List<String> headers, List<StatRow> rows, int limit,
                               Function<StatRow, List<String>> cells, String empty, Function<StatRow, Float> share) {
        final List<Row> out = new ArrayList<>();
        for (StatRow row : rows) {
            if (out.size() >= limit) {
                break;
            }
            out.add(new Row(cells.apply(row), share.apply(row)));
        }
        if (rows.size() > limit) {
            out.add(new Row(List.of("+" + (rows.size() - limit) + " more"), -2f));
        }
        return new Table(title, headers, out, empty);
    }

    /** Coins in and out of all types with a prefix: {@code [in, out]} (out as a positive number). */
    private static double[] flows(DataView view, String prefix) {
        double in = 0;
        double out = 0;
        for (Map.Entry<String, StatRow> entry : view.totalsByType().entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                in += in(entry.getValue());
                out += out(entry.getValue());
            }
        }
        return new double[]{in, out};
    }

    /** {@code ENCHANTED_DIAMOND} to {@code Enchanted Diamond}; names that are already readable stay. */
    static String pretty(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return "(none)";
        }
        if (!key.equals(key.toUpperCase(Locale.ROOT)) && !key.equals(key.toLowerCase(Locale.ROOT))) {
            return key;
        }
        final StringBuilder out = new StringBuilder();
        for (String word : key.toLowerCase(Locale.ROOT).split("[_\\s]+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            if (ACRONYMS.contains(word)) {
                out.append(word.toUpperCase(Locale.ROOT));
            } else {
                out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    static double coins(StatRow row) {
        return row.coins() == null ? 0 : row.coins();
    }

    static double amount(StatRow row) {
        return row.amount() == null ? 0 : row.amount();
    }

    static long count(StatRow row) {
        return row.count() == null ? 0 : row.count();
    }

    static long dur(StatRow row) {
        return row.durationMs() == null ? 0 : row.durationMs();
    }

    static double in(StatRow row) {
        return row.coinsIn() == null ? 0 : row.coinsIn();
    }

    static double out(StatRow row) {
        return row.coinsOut() == null ? 0 : Math.abs(row.coinsOut());
    }
}
