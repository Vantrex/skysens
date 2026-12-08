package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiQueryService.Scope;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Breakdown;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Heading;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Layer;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Slice;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.StackedChart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.shared.bi.api.NetworthCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthContainerDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesPoint;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.NetworthSyncState;
import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.bi.event.NetworthSources;
import org.jetbrains.annotations.Nullable;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * The Networth tab (T081): what the player owns (coins, items, containers) as the backend holds it from the mod's
 * readings, and how it changed over the range. Needs a single profile; the member selector gives the co-op total.
 * <p>
 * Three switches shape every number and are remembered in the config: buy order / insta buy (bazaar items only),
 * cosmetics and soulbound items included or not. The backend returns all 8 combinations per category, so the
 * switches only recompute the numbers, except the item list, which the backend sorts and filters (a new, cached
 * request).
 */
final class NetworthTab {

    /** Top categories of the chart; the rest is "Other". */
    private static final int CHART_LAYERS = 6;
    private static final int ITEMS_STEP = 25;
    private static final int ITEMS_MAX = 500;
    private static final int CONTAINER_ROWS = 20;
    private static final int UNPRICED_ROWS = 10;
    private static final List<String> COIN_CATEGORIES = List.of(NetworthCategories.PURSE,
            NetworthCategories.BANK_COOP, NetworthCategories.BANK_PERSONAL);

    private static int version;
    private static int itemRows = ITEMS_STEP;
    /** The sub-view: what the mod tracked (false) or Networth (API), computed now from the Hypixel API (true). */
    private static boolean apiView;

    private NetworthTab() {
    }

    /** Bumped when a switch or the item page size changes, so the screen reloads the tab at once. */
    static int version() {
        return version;
    }

    /** The tab's blocks, or the problem that stopped them; both null while loading. */
    record Result(@Nullable List<Block> blocks, @Nullable BiQueryService.QueryException problem) {
        boolean loading() {
            return blocks == null && problem == null;
        }
    }

    /** The blocks shown when no single profile is selected. */
    static List<Block> pickProfile() {
        return List.of(new Note("Pick a profile", "Networth is kept per SkyBlock profile. Choose a profile at the "
                + "top right.", NoteKind.INFO));
    }

    /** The blocks shown in the session view, which has no networth. */
    static List<Block> noSession() {
        return List.of(new Note("Networth has no session view", "Networth comes from the backend. Pick Today or a "
                + "longer range.", NoteKind.INFO));
    }

    /** Whether the Networth (API) sub-view is shown. */
    static boolean apiView() {
        return apiView;
    }

    /** The sub-view switch at the top of both views. */
    static Block viewChips() {
        return new Chips("View", List.of(
                new Chip("Tracked", !apiView, () -> {
                    apiView = false;
                    version++;
                }),
                new Chip("Networth (API)", apiView, () -> {
                    apiView = true;
                    version++;
                })));
    }

    /** Bumps the version, so the screen reloads the tab (a "Try again" or "Refresh" chip). */
    static void bump() {
        version++;
    }

    // ------------------------------------------------------------------ switches

    /** The three switches as read from the config. */
    record Settings(boolean insta, boolean cosmetics, boolean soulbound) {
        static Settings current() {
            final var bi = SkysensConfig.getInstance().biCategory;
            return new Settings(bi.networthInstaBuy, bi.networthCosmetics, bi.networthSoulbound);
        }

        /** The number of a category (or total) under these switches. */
        double pick(NetworthValues v) {
            final double base = cosmetics ? (insta ? v.valueIb() : v.valueBo()) : (insta ? v.ncIb() : v.ncBo());
            final double sb = cosmetics ? (insta ? v.sbIb() : v.sbBo()) : (insta ? v.ncSbIb() : v.ncSbBo());
            return Math.max(0, soulbound ? base : base - sb);
        }

        /** The value of one item under these switches (what the backend sorts by, see its {@code ItemFilter}). */
        double pick(NetworthItemDto item) {
            final double full = num(insta ? item.valueIb() : item.valueBo());
            final double base = cosmetics ? full : num(insta ? item.ncIb() : item.ncBo());
            if (soulbound) {
                return base;
            }
            if (Boolean.TRUE.equals(item.soulbound())) {
                return 0;
            }
            double sb = num(insta ? item.soulboundIb() : item.soulboundBo());
            if (!cosmetics && full > 0) {
                sb *= base / full;
            }
            return Math.max(0, base - sb);
        }
    }

    private static void change(Runnable edit) {
        edit.run();
        SkysensConfig.getInstance().saveNow();
        version++;
    }

    static Block priceChips(Settings s) {
        return new Chips("Prices", List.of(
                new Chip("Buy order", !s.insta(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthInstaBuy = false)),
                new Chip("Insta buy", s.insta(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthInstaBuy = true))));
    }

    static Block cosmeticChips(Settings s) {
        return new Chips("Cosmetics", List.of(
                new Chip("Included", s.cosmetics(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthCosmetics = true)),
                new Chip("Excluded", !s.cosmetics(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthCosmetics = false))));
    }

    static Block soulboundChips(Settings s) {
        return new Chips("Soulbound", List.of(
                new Chip("Included", s.soulbound(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthSoulbound = true)),
                new Chip("Excluded", !s.soulbound(), () -> change(() ->
                        SkysensConfig.getInstance().biCategory.networthSoulbound = false))));
    }

    // ------------------------------------------------------------------ loading

    /** The requests of the tab for one profile, member and range. */
    static final class Load {
        private final DashboardRange range;
        private final long now;
        private final ZoneId zone;
        private final int coopSize;
        private final Settings settings = Settings.current();
        private final CompletableFuture<NetworthLatestResponse> latest;
        private final CompletableFuture<NetworthSeriesResponse> series;
        private final CompletableFuture<NetworthItemsResponse> items;
        private @Nullable Result result;

        /** @param coopSize members of the co-op as read in game, or -1 if not known */
        Load(BiQueryService queries, DashboardRange range, String profileId, @Nullable String member, int coopSize,
             long now) {
            this.range = range;
            this.now = now;
            this.zone = ZoneId.systemDefault();
            this.coopSize = coopSize;
            final Scope scope = new Scope(profileId, range.from(now, zone), range.to(zone), member);
            latest = queries.networthLatest(new Scope(profileId, null, range.to(zone), member));
            series = queries.networthSeries(scope, Objects.requireNonNull(range.bucket()));
            items = queries.networthItems(new Scope(profileId, null, null, member),
                    settings.insta() ? NetworthPriceMode.IB : NetworthPriceMode.BO, !settings.cosmetics(),
                    !settings.soulbound(), null, itemRows, 0);
        }

        /** Never blocks. */
        Result poll() {
            if (result != null) {
                return result;
            }
            final List<CompletableFuture<?>> all = List.of(latest, series, items);
            for (CompletableFuture<?> future : all) {
                if (!future.isDone()) {
                    return new Result(null, null);
                }
            }
            for (CompletableFuture<?> future : all) {
                if (future.isCompletedExceptionally()) {
                    BiQueryService.QueryException problem = null;
                    try {
                        future.join();
                    } catch (RuntimeException e) {
                        problem = BiQueryService.problemOf(e);
                    }
                    result = new Result(null, problem != null ? problem : new BiQueryService.QueryException(
                            BiQueryService.Problem.UNREACHABLE, "request failed"));
                    return result;
                }
            }
            result = new Result(build(latest.join(), series.join(), items.join()), null);
            return result;
        }

        private List<Block> build(NetworthLatestResponse current, NetworthSeriesResponse history,
                                  NetworthItemsResponse itemList) {
            final List<Block> out = new ArrayList<>();
            out.add(viewChips());
            out.add(priceChips(settings));
            out.add(cosmeticChips(settings));
            out.add(soulboundChips(settings));
            final List<NetworthCategoryDto> categories = current.categories() == null ? List.of()
                    : current.categories();
            final boolean coop = QueryParams.MEMBER_ALL.equals(current.member());
            if (categories.isEmpty()) {
                out.add(new Note("No networth data yet", "Nothing was recorded for this profile"
                        + (coop ? " and co-op" : "") + ". With BI on, SkySens reads your inventory, armor and the "
                        + "containers you open (ender chest, backpacks, sacks, wardrobe, accessory bag and more); "
                        + "it never opens a menu itself. Open a few and the first reading shows up here within a "
                        + "few minutes.", NoteKind.INFO));
                return out;
            }
            if (current.syncState() == NetworthSyncState.OUT_OF_SYNC) {
                out.add(new Note("Item list out of sync", "The item list of this profile is incomplete"
                        + (current.outOfSyncSince() == null ? "" : " since " + age(now, current.outOfSyncSince())
                        + " ago") + ", so the top items below may be missing or outdated. The totals are still "
                        + "right. SkySens sends the full list again by itself (at the next reading, or after 7 "
                        + "days at the latest).", NoteKind.WARNING));
            }
            final NetworthValues totals = current.totals() == null ? sum(categories) : current.totals();
            kpis(out, current, history, categories, totals, itemList);
            stackedChart(out, history, categories);
            out.add(new Breakdown("Networth by category", slices(categories), ValueFormat.COINS, "Nothing to show"));
            if (coop) {
                coopBlocks(out, current);
            }
            out.add(new Heading("Items"));
            itemsTable(out, itemList, coop, current.members());
            unpricedTable(out, itemList, coop, current.members());
            containersTable(out, current.containers(), coop, current.members());
            out.add(new Note("About these numbers", "The buy order / insta buy switch only changes bazaar items. "
                    + "Containers keep their last reading until you open them again (the mod never opens anything "
                    + "itself), so a container's age tells how current its value is. Values are frozen at the time "
                    + "of the reading.", NoteKind.INFO));
            return out;
        }

        // ---------------------------------------------------------------- kpis

        private void kpis(List<Block> out, NetworthLatestResponse current, NetworthSeriesResponse history,
                          List<NetworthCategoryDto> categories, NetworthValues totals, NetworthItemsResponse itemList) {
            final double total = settings.pick(totals);
            double liquid = 0;
            NetworthCategoryDto biggest = null;
            double biggestValue = 0;
            long unpriced = 0;
            for (NetworthCategoryDto category : categories) {
                if (category.values() == null) {
                    continue;
                }
                final double value = settings.pick(category.values());
                if (COIN_CATEGORIES.contains(category.category())) {
                    liquid += value;
                }
                if (value > biggestValue) {
                    biggestValue = value;
                    biggest = category;
                }
                unpriced += category.unpriced() == null ? 0 : category.unpriced();
            }
            final double[] ends = chartEnds(history);
            final Kpi change = ends == null ? new Kpi("Change", "-", "needs two readings in the range")
                    : new Kpi("Change", Format.signedCoins(ends[1] - ends[0]), range.label());
            final NetworthContainerDto oldest = oldestContainer(current.containers());
            final int unpricedListed = itemList.unpriced() == null ? 0 : itemList.unpriced().size();
            out.add(new KpiRow(List.of(
                    new Kpi("Networth", Format.compact(total), settings.insta() ? "insta buy" : "buy order"),
                    change,
                    new Kpi("Liquid coins", Format.compact(liquid), "purse and banks"),
                    new Kpi("Biggest", biggest == null ? "-" : pretty(biggest.category()),
                            biggest == null ? null : Format.compact(biggestValue)))));
            out.add(new KpiRow(List.of(
                    new Kpi("Unpriced items", Format.count(Math.max(unpriced, unpricedListed)), "valued 0"),
                    new Kpi("Oldest container", oldest == null ? "-" : pretty(oldest.container()),
                            oldest == null ? null : "seen " + age(now, oldest.lastSeen()) + " ago"))));
        }

        /** Totals of the first and the last point with data, or null with fewer than two. */
        private @Nullable double[] chartEnds(NetworthSeriesResponse response) {
            final List<NetworthSeriesPoint> points = response.points() == null ? List.of() : response.points();
            if (points.size() < 2) {
                return null;
            }
            return new double[]{pointTotal(points.getFirst()), pointTotal(points.getLast())};
        }

        private double pointTotal(NetworthSeriesPoint point) {
            double sum = 0;
            for (NetworthCategoryDto category : point.categories() == null ? List.<NetworthCategoryDto>of()
                    : point.categories()) {
                if (category.values() != null) {
                    sum += settings.pick(category.values());
                }
            }
            return sum;
        }

        // ---------------------------------------------------------------- chart

        private void stackedChart(List<Block> out, NetworthSeriesResponse response,
                                  List<NetworthCategoryDto> categories) {
            final SeriesBucket bucket = Objects.requireNonNull(range.bucket());
            final List<NetworthSeriesPoint> points = response.points() == null ? List.of() : response.points();
            ZoneId chartZone = zone;
            if (response.timeZone() != null) {
                try {
                    chartZone = ZoneId.of(response.timeZone());
                } catch (DateTimeException ignored) {
                    // the request zone stays
                }
            }
            final Long from = range.from(now, zone);
            final long gridFrom;
            if (from != null) {
                gridFrom = from;
            } else if (points.isEmpty() || points.getFirst().bucketStart() == null) {
                out.add(new StackedChart("Networth over time", List.of(), List.of(), new double[0][0],
                        ValueFormat.COINS, "No readings yet", null));
                return;
            } else {
                final long earliest = DashboardRange.bucketStart(Instant.ofEpochMilli(now).atZone(chartZone),
                        SeriesBucket.WEEK).minusWeeks(DashboardRange.MAX_ALL_WEEKS - 1L).toInstant().toEpochMilli();
                gridFrom = Math.max(points.getFirst().bucketStart(), earliest);
            }
            final Long to = range.to(zone);
            final long gridEnd = to != null ? DashboardRange.bucketEnd(to - 1, bucket, chartZone)
                    : range.gridEnd(now, chartZone);
            final List<Long> grid = DashboardRange.grid(gridFrom, gridEnd, bucket, chartZone);
            final int n = grid.size() - 1;

            // layers: the biggest categories now, the rest as "Other"
            final List<NetworthCategoryDto> ranked = ranked(categories);
            final List<String> top = new ArrayList<>();
            for (NetworthCategoryDto c : ranked) {
                if (top.size() < CHART_LAYERS) {
                    top.add(c.category());
                }
            }
            final List<Layer> layers = new ArrayList<>();
            for (int i = 0; i < top.size(); i++) {
                layers.add(new Layer(pretty(top.get(i)), BlockRenderer.PALETTE[i % BlockRenderer.PALETTE.length]));
            }
            layers.add(new Layer(BlockRenderer.OTHER, BlockRenderer.OTHER_COLOUR));
            final double[][] values = new double[layers.size()][n];

            // each point holds the whole state at the end of its bucket: it stays until the next point
            final Map<Long, NetworthSeriesPoint> byStart = new HashMap<>();
            NetworthSeriesPoint carried = null;
            for (NetworthSeriesPoint point : points) {
                if (point.bucketStart() == null) {
                    continue;
                }
                byStart.put(point.bucketStart(), point);
                if (point.bucketStart() < gridFrom && (carried == null || point.bucketStart() > carried.bucketStart())) {
                    carried = point;
                }
            }
            final List<Bar> bars = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                final long start = grid.get(i);
                final long end = grid.get(i + 1);
                final NetworthSeriesPoint point = byStart.get(start);
                if (point != null) {
                    carried = point;
                }
                final float future = fraction(Math.min(end, Math.max(start, now)), start, end);
                final boolean hasData = carried != null && future > 0f;
                if (hasData) {
                    for (NetworthCategoryDto c : carried.categories() == null ? List.<NetworthCategoryDto>of()
                            : carried.categories()) {
                        if (c.values() != null) {
                            final int index = top.indexOf(c.category());
                            values[index >= 0 ? index : layers.size() - 1][i] += settings.pick(c.values());
                        }
                    }
                }
                // before the first reading: hatched, like "not tracked" in the other charts
                bars.add(new Bar(start, end, DashboardRange.axisLabel(start, bucket, chartZone),
                        DashboardRange.tooltipLabel(start, end, bucket, chartZone), 0, 0,
                        hasData || future <= 0f ? new float[0] : new float[]{0f, future}, future, hasData));
            }
            out.add(new StackedChart("Networth over time", bars, layers, values, ValueFormat.COINS,
                    "No readings in this range", "Value at the end of each " + bucket.name().toLowerCase(Locale.ROOT)
                    + " (" + chartZone.getId() + "). Between readings the last known value is kept."));
        }

        /** Categories with a value under the current switches, biggest first. */
        private List<NetworthCategoryDto> ranked(List<NetworthCategoryDto> categories) {
            final List<NetworthCategoryDto> ranked = new ArrayList<>(categories);
            ranked.removeIf(c -> c.values() == null || settings.pick(c.values()) <= 0);
            ranked.sort(Comparator.comparingDouble((NetworthCategoryDto c) -> settings.pick(c.values())).reversed());
            return ranked;
        }

        // ---------------------------------------------------------------- tables

        private List<Slice> slices(List<NetworthCategoryDto> categories) {
            final List<NetworthCategoryDto> ranked = ranked(categories);
            final List<Slice> out = new ArrayList<>();
            double other = 0;
            for (int i = 0; i < ranked.size(); i++) {
                final NetworthCategoryDto c = ranked.get(i);
                final double value = settings.pick(c.values());
                if (i < CHART_LAYERS) {
                    out.add(new Slice(pretty(c.category()), value,
                            c.items() == null || c.items() <= 0 ? "" : Format.count(c.items()) + " items"));
                } else {
                    other += value;
                }
            }
            if (other > 0) {
                out.add(new Slice(BlockRenderer.OTHER, other, ""));
            }
            return out;
        }

        private void itemsTable(List<Block> out, NetworthItemsResponse response, boolean coop,
                                @Nullable List<NetworthMemberDto> members) {
            final List<NetworthItemDto> items = response.items() == null ? List.of() : response.items();
            final List<Row> rows = new ArrayList<>();
            final double max = items.isEmpty() ? 1 : Math.max(1, settings.pick(items.getFirst()));
            for (NetworthItemDto item : items) {
                final double value = settings.pick(item);
                final List<String> cells = new ArrayList<>();
                cells.add(itemLabel(item));
                cells.add(pretty(item.container()));
                if (coop) {
                    cells.add(ownerName(item.owner(), members));
                }
                cells.add(Format.count(item.count() == null ? 1 : item.count()));
                cells.add(Boolean.TRUE.equals(item.unpriced()) ? "?" : Format.compact(value));
                rows.add(new Row(cells, (float) Math.min(1, value / max)));
            }
            final long total = response.total() == null ? items.size() : response.total();
            if (total > items.size()) {
                rows.add(new Row(List.of("+" + Format.count(total - items.size()) + " more"), -2f));
            }
            final List<String> headers = coop ? List.of("Item", "Container", "Owner", "Count", "Value")
                    : List.of("Item", "Container", "Count", "Value");
            out.add(new Table("Top items", headers, rows, "No items recorded"));
            if (total > items.size() && items.size() < ITEMS_MAX) {
                out.add(new Chips("", List.of(new Chip("Show " + ITEMS_STEP + " more items", false, () -> {
                    itemRows = Math.min(ITEMS_MAX, itemRows + ITEMS_STEP);
                    version++;
                }))));
            }
            out.add(new Note("Markers", "SB: soulbound.  C: cosmetic.  ?: no price found, valued 0.", NoteKind.INFO));
        }

        private void unpricedTable(List<Block> out, NetworthItemsResponse response, boolean coop,
                                   @Nullable List<NetworthMemberDto> members) {
            final List<NetworthItemDto> unpriced = response.unpriced() == null ? List.of() : response.unpriced();
            if (unpriced.isEmpty()) {
                return;
            }
            final List<Row> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(UNPRICED_ROWS, unpriced.size()); i++) {
                final NetworthItemDto item = unpriced.get(i);
                final List<String> cells = new ArrayList<>();
                cells.add(itemLabel(item));
                cells.add(pretty(item.container()));
                if (coop) {
                    cells.add(ownerName(item.owner(), members));
                }
                cells.add(Format.count(item.count() == null ? 1 : item.count()));
                rows.add(new Row(cells, -1f));
            }
            if (unpriced.size() > UNPRICED_ROWS) {
                rows.add(new Row(List.of("+" + (unpriced.size() - UNPRICED_ROWS) + " more"), -2f));
            }
            out.add(new Table("Unpriced items (counted as 0)", coop ? List.of("Item", "Container", "Owner", "Count")
                    : List.of("Item", "Container", "Count"), rows, "None"));
        }

        private void containersTable(List<Block> out, @Nullable List<NetworthContainerDto> containers, boolean coop,
                                     @Nullable List<NetworthMemberDto> members) {
            final List<NetworthContainerDto> sorted = new ArrayList<>(containers == null ? List.of() : containers);
            // oldest first: the stale ones are the ones to open again
            sorted.sort(Comparator.comparingLong(c -> c.lastSeen() == null ? Long.MIN_VALUE : c.lastSeen()));
            final List<Row> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(CONTAINER_ROWS, sorted.size()); i++) {
                final NetworthContainerDto c = sorted.get(i);
                final List<String> cells = new ArrayList<>();
                cells.add(pretty(c.container()));
                if (coop) {
                    cells.add(ownerName(c.owner(), members));
                }
                cells.add(Format.count(c.items() == null ? 0 : c.items()));
                cells.add(c.value() == null ? "-" : Format.compact(c.value()));
                cells.add(lastSeen(c));
                rows.add(new Row(cells, -1f));
            }
            if (sorted.size() > CONTAINER_ROWS) {
                rows.add(new Row(List.of("+" + (sorted.size() - CONTAINER_ROWS) + " more"), -2f));
            }
            out.add(new Table("Containers, oldest reading first", coop
                    ? List.of("Container", "Owner", "Items", "Value (buy order)", "Last seen")
                    : List.of("Container", "Items", "Value (buy order)", "Last seen"), rows, "No containers read yet"));
        }

        private String lastSeen(NetworthContainerDto c) {
            if (NetworthSources.INVENTORY.equals(c.source())) {
                return "now";
            }
            if (c.lastSeen() == null) {
                return "-";
            }
            final String age = age(now, c.lastSeen()) + " ago";
            return NetworthSources.CHAT_DELTA.equals(c.source()) ? age + " (menu + chat)" : age;
        }

        // ---------------------------------------------------------------- co-op

        private void coopBlocks(List<Block> out, NetworthLatestResponse current) {
            final List<NetworthMemberDto> members = current.members() == null ? List.of() : current.members();
            final int sharing = current.sharingMembers() != null ? current.sharingMembers() : members.size();
            final int size = current.memberCount() != null ? current.memberCount() : coopSize;
            double max = 1;
            for (NetworthMemberDto member : members) {
                if (member.totals() != null) {
                    max = Math.max(max, settings.pick(member.totals()));
                }
            }
            final List<NetworthMemberDto> sorted = new ArrayList<>(members);
            sorted.sort(Comparator.comparingDouble((NetworthMemberDto m) ->
                    m.totals() == null ? 0 : settings.pick(m.totals())).reversed());
            final List<Row> rows = new ArrayList<>();
            for (NetworthMemberDto member : sorted) {
                final double value = member.totals() == null ? 0 : settings.pick(member.totals());
                rows.add(new Row(List.of(member.name() == null ? shortId(member.member()) : member.name(),
                        Format.compact(value)), (float) (value / max)));
            }
            out.add(new Heading("Co-op"));
            out.add(new Table(size > 0 ? sharing + " of " + size + " members share" : sharing + " members share",
                    List.of("Member", "Networth"), rows, "Nobody shares"));
            out.add(new Note("Why the members add up to more", "Every member's total includes the shared co-op "
                    + "bank, so the rows add up to more than the co-op total, which counts the bank once. Only "
                    + "members who share are included.", NoteKind.INFO));
        }
    }

    // ------------------------------------------------------------------ helpers

    private static @Nullable NetworthContainerDto oldestContainer(@Nullable List<NetworthContainerDto> containers) {
        NetworthContainerDto oldest = null;
        for (NetworthContainerDto c : containers == null ? List.<NetworthContainerDto>of() : containers) {
            if (c.lastSeen() != null && !NetworthSources.INVENTORY.equals(c.source())
                    && (oldest == null || c.lastSeen() < oldest.lastSeen())) {
                oldest = c;
            }
        }
        return oldest;
    }

    private static NetworthValues sum(List<NetworthCategoryDto> categories) {
        final double[] s = new double[8];
        for (NetworthCategoryDto c : categories) {
            final NetworthValues v = c.values();
            if (v != null) {
                s[0] += v.valueBo();
                s[1] += v.valueIb();
                s[2] += v.ncBo();
                s[3] += v.ncIb();
                s[4] += v.sbBo();
                s[5] += v.sbIb();
                s[6] += v.ncSbBo();
                s[7] += v.ncSbIb();
            }
        }
        return new NetworthValues(s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7]);
    }

    /** The name with the markers SB (soulbound), C (cosmetic) and ? (unpriced). */
    private static String itemLabel(NetworthItemDto item) {
        final StringBuilder out = new StringBuilder(item.name() != null ? item.name() : pretty(item.itemId()));
        if (item.level() != null) {
            out.insert(0, "[Lvl " + item.level() + "] ");
        }
        if (Boolean.TRUE.equals(item.soulbound())) {
            out.append(" SB");
        }
        if (Boolean.TRUE.equals(item.cosmetic())) {
            out.append(" C");
        }
        if (Boolean.TRUE.equals(item.unpriced())) {
            out.append(" ?");
        }
        return out.toString();
    }

    private static String ownerName(@Nullable String owner, @Nullable List<NetworthMemberDto> members) {
        if (owner == null) {
            return "-";
        }
        for (NetworthMemberDto member : members == null ? List.<NetworthMemberDto>of() : members) {
            if (owner.equalsIgnoreCase(member.member()) && member.name() != null) {
                return member.name();
            }
        }
        return shortId(owner);
    }

    static String shortId(@Nullable String id) {
        return id == null ? "?" : id.substring(0, Math.min(8, id.length()));
    }

    /** {@code ENDER_CHEST_3} to {@code Ender Chest 3}. */
    static String pretty(@Nullable String key) {
        return key == null ? "-" : DashboardTabs.pretty(key.replace(';', ' '));
    }

    /** {@code 12d 4h}: how long before {@code now} the time was. */
    static String age(long now, long at) {
        return Format.duration(Math.max(0, now - at));
    }

    private static float fraction(long time, long start, long end) {
        return end <= start ? 0f : Math.max(0f, Math.min(1f, (time - start) / (float) (end - start)));
    }

    private static double num(@Nullable Double value) {
        return value == null ? 0 : value;
    }
}
