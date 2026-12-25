package de.vantrex.skysens.client.features.bi.dashboard;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a dashboard tab shows: a vertical list of blocks, built from the loaded data by {@link DashboardTabs} and
 * drawn by {@link BlockRenderer}. Immutable, so the render thread can draw them while new data loads.
 */
final class Blocks {

    private Blocks() {
    }

    sealed interface Block permits KpiRow, Chart, LineChart, StackedChart, Breakdown, Chips, Table, Note, Pair, Heading,
            Skeleton, Choice, Footnote {
    }

    /** One headline number. {@code sub}: a small second line (e.g. "per hour", "of 7 days"). */
    record Kpi(String label, String value, @Nullable String sub) {
    }

    record KpiRow(List<Kpi> kpis) implements Block {
    }

    /** How chart values are printed. */
    enum ValueFormat {
        COINS, DURATION, COUNT,
        /** A small ratio, e.g. drops per 100 runs: two decimals. */
        DECIMAL
    }

    /**
     * One bucket of a chart. {@code up}: the value above the axis; {@code down}: a second value drawn below the axis
     * (diverging charts: coins in / out), 0 otherwise. {@code untracked}: pairs of {@code [from, to)} fractions of
     * the bucket in which nothing was tracked; {@code future}: the fraction from which the bucket lies in the future.
     * {@code hasData}: the backend returned a point for it.
     */
    record Bar(long start, long end, String label, String tooltipLabel, double up, double down, float[] untracked,
               float future, boolean hasData) {

        /** Tracked share of the past part of the bucket, 0..1. */
        float trackedShare() {
            final float past = Math.min(1f, future);
            if (past <= 0f) {
                return 0f;
            }
            float off = 0f;
            for (int i = 0; i + 1 < untracked.length; i += 2) {
                off += Math.max(0f, Math.min(untracked[i + 1], past) - Math.min(untracked[i], past));
            }
            return Math.max(0f, 1f - off / past);
        }
    }

    /**
     * A bar chart over time. {@code diverging}: {@code up} and {@code down} are drawn on both sides of the axis with
     * the two legend labels. {@code note}: small text under the chart (time zone, adjustments).
     */
    record Chart(String title, List<Bar> bars, ValueFormat format, boolean diverging, String upLabel,
                 String downLabel, @Nullable String note) implements Block {
    }

    /** One line of a {@link LineChart}: a value per bucket of the chart's grid, {@code NaN} = no point (a gap). */
    record Line(String label, int colour, double[] values) {
    }

    /**
     * A line chart over time on the same bucket grid as {@link Chart} ({@code grid}: the buckets with their labels,
     * "not tracked" spans and future part; their values are not used). A bucket without a value breaks the line, so
     * untracked time is a gap, never a zero. {@code zeroBased}: the value axis always includes 0 (profit), else it
     * fits the values (purse). {@code empty}: the text when no line has a single point.
     */
    record LineChart(String title, List<Bar> grid, List<Line> lines, ValueFormat format, boolean zeroBased,
                     String empty, @Nullable String note) implements Block {
    }

    /**
     * The untracked parts of a chart's buckets as {@code {from, to}} x positions, with touching ones joined across
     * bucket borders, so each is drawn once. {@code left}: the plot's left edge, {@code slot}: the width of a bucket.
     */
    static List<int[]> untrackedSpans(List<Bar> bars, int left, float slot) {
        final List<int[]> spans = new ArrayList<>();
        for (int i = 0; i < bars.size(); i++) {
            final float[] untracked = bars.get(i).untracked();
            final float x0 = left + i * slot;
            for (int s = 0; s + 1 < untracked.length; s += 2) {
                final int from = Math.round(x0 + untracked[s] * slot);
                final int to = Math.round(x0 + untracked[s + 1] * slot);
                final int[] last = spans.isEmpty() ? null : spans.get(spans.size() - 1);
                if (last != null && from <= last[1]) {
                    last[1] = Math.max(last[1], to);
                } else if (to > from) {
                    spans.add(new int[] {from, to});
                }
            }
        }
        return spans;
    }

    /** One stack layer of a {@link StackedChart}: its label and colour. */
    record Layer(String label, int colour) {
    }

    /**
     * A stacked bar chart over time on a {@link Bar} grid (values of the grid are not used): {@code values[layer][bucket]}
     * is the height of one layer in one bucket, 0 or {@code NaN} = none. Buckets without {@code hasData} are drawn
     * hatched ("no reading yet"). {@code empty}: the text when there is nothing to draw.
     */
    record StackedChart(String title, List<Bar> grid, List<Layer> layers, double[][] values, ValueFormat format,
                        String empty, @Nullable String note) implements Block {
    }

    /** One part of a {@link Breakdown}. */
    record Slice(String label, double value, String detail) {
    }

    /**
     * Where a total comes from: one 100% stacked bar with a legend below (value and share per part). Parts are
     * positive and sorted; the tab folds the tail into "Other".
     */
    record Breakdown(String title, List<Slice> slices, ValueFormat format, String empty) implements Block {
    }

    /** A clickable choice in a {@link Chips} row. */
    record Chip(String label, boolean selected, Runnable action) {
    }

    /** A row of choices (e.g. which tracker and which boss); {@code label} on the left, may be empty. */
    record Chips(String label, List<Chip> chips) implements Block {
    }

    /** A table row. {@code share}: 0..1 for the inline share bar behind the first column, or negative for none. */
    record Row(List<String> cells, float share) {
    }

    /** A titled table; columns after the first are right-aligned. */
    record Table(String title, List<String> headers, List<Row> rows, String emptyText) implements Block {
    }

    enum NoteKind {
        INFO, LOCAL, WARNING
    }

    record Note(String title, String text, NoteKind kind) implements Block {
    }

    /** A note with a button per choice below its text; the buttons wrap onto further rows. */
    record Choice(String title, String text, List<Chip> choices) implements Block {
    }

    /** A section title: a label with a thin rule, grouping the blocks below it. */
    record Heading(String title) implements Block {
    }

    /**
     * A placeholder card while its data is computed: the title and {@code rows} pulsing grey bars ({@code kpis}: drawn
     * as a row of {@code rows} KPI cards instead).
     */
    record Skeleton(String title, int rows, boolean kpis) implements Block {
    }

    /** Small text without a card that explains something about the whole page. */
    record Footnote(String text) implements Block {
    }

    /** Appends {@code text} once, if there is one and the page has a chart over time for it to explain. */
    static void addFootnote(List<Block> blocks, @Nullable String text) {
        if (text != null && blocks.stream().anyMatch(Blocks::hasTimeChart)) {
            blocks.add(new Footnote(text));
        }
    }

    private static boolean hasTimeChart(Block block) {
        return switch (block) {
            case Chart chart -> true;
            case LineChart chart -> true;
            case StackedChart chart -> true;
            case Pair pair -> hasTimeChart(pair.left()) || hasTimeChart(pair.right());
            default -> false;
        };
    }

    /**
     * Whether the page is nothing but a message (a note, or a choice such as picking a profile), which is then shown
     * as a centred card of limited width instead of a full width strip.
     */
    static boolean isLoneMessage(List<Block> blocks) {
        return blocks.size() == 1 && (blocks.get(0) instanceof Note || blocks.get(0) instanceof Choice);
    }

    /** Two blocks side by side (one under the other on narrow windows). */
    record Pair(Block left, Block right) implements Block {
    }
}
