package de.vantrex.skysens.client.features.bi.dashboard;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What a dashboard tab shows: a vertical list of blocks, built from the loaded data by {@link DashboardTabs} and
 * drawn by {@link BlockRenderer}. Immutable, so the render thread can draw them while new data loads.
 */
final class Blocks {

    private Blocks() {
    }

    sealed interface Block permits KpiRow, Chart, Table, Note, Pair {
    }

    /** One headline number. {@code sub}: a small second line (e.g. "per hour", "of 7 days"). */
    record Kpi(String label, String value, @Nullable String sub) {
    }

    record KpiRow(List<Kpi> kpis) implements Block {
    }

    /** How chart values are printed. */
    enum ValueFormat {
        COINS, DURATION, COUNT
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

    /** Two blocks side by side (one under the other on narrow windows). */
    record Pair(Block left, Block right) implements Block {
    }
}
