package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Pair;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws dashboard {@link Blocks} in the config screen's look: cards in the theme colours, {@link UiText} fonts.
 * Charts and tables are plain fills. Hovering a chart bar fills the {@link Tooltip} that the screen draws on top.
 */
final class BlockRenderer {

    static final int GAP = 8;
    private static final int PAD = 10;
    private static final int KPI_H = 50;
    private static final int PLOT_H = 96;
    private static final int AXIS_W = 36;
    private static final int ROW_H = 12;
    private static final int TITLE_H = 16;
    /** Two blocks of a {@link Pair} sit side by side from this width on. */
    private static final int PAIR_MIN_W = 380;
    /** Coins out in diverging charts (coins in use the accent). */
    private static final int OUT_COLOUR = 0xFFE0804A;

    /** Lines to show next to the mouse, drawn by the screen above everything else. */
    static final class Tooltip {
        final List<String> lines = new ArrayList<>();
        int x;
        int y;

        void clear() {
            lines.clear();
        }

        void set(int x, int y, List<String> lines) {
            this.x = x;
            this.y = y;
            this.lines.clear();
            this.lines.addAll(lines);
        }
    }

    private BlockRenderer() {
    }

    // ------------------------------------------------------------------ measuring

    static int height(Block block, int w) {
        return switch (block) {
            case KpiRow row -> KPI_H;
            case Chart chart -> chartHeight(chart, w);
            case Table table -> TITLE_H + PAD + ROW_H + Math.max(1, table.rows().size()) * ROW_H + PAD - 2;
            case Note note -> PAD + TITLE_H + UiText.wrap(note.text(), w - 2 * PAD).size() * 10 + PAD - 4;
            case Pair pair -> w >= PAIR_MIN_W
                    ? Math.max(height(pair.left(), half(w)), height(pair.right(), half(w)))
                    : height(pair.left(), w) + GAP + height(pair.right(), w);
        };
    }

    static int heightOf(List<Block> blocks, int w) {
        int h = 0;
        for (Block block : blocks) {
            h += height(block, w) + GAP;
        }
        return Math.max(0, h - GAP);
    }

    private static int half(int w) {
        return (w - GAP) / 2;
    }

    private static int chartHeight(Chart chart, int w) {
        int h = PAD + TITLE_H + PLOT_H + 14;
        if (chart.note() != null) {
            h += UiText.wrap(chart.note(), w - 2 * PAD).size() * 10;
        }
        return h + PAD - 4;
    }

    // ------------------------------------------------------------------ drawing

    static void render(GuiGraphicsExtractor g, Block block, int x, int y, int w, int mouseX, int mouseY,
                       Tooltip tooltip) {
        switch (block) {
            case KpiRow row -> renderKpis(g, row, x, y, w);
            case Chart chart -> renderChart(g, chart, x, y, w, mouseX, mouseY, tooltip);
            case Table table -> renderTable(g, table, x, y, w, height(table, w), mouseX, mouseY);
            case Note note -> renderNote(g, note, x, y, w, height(note, w));
            case Pair pair -> {
                if (w >= PAIR_MIN_W) {
                    final int hw = half(w);
                    final int h = height(pair, w);
                    renderStretched(g, pair.left(), x, y, hw, h, mouseX, mouseY, tooltip);
                    renderStretched(g, pair.right(), x + hw + GAP, y, w - hw - GAP, h, mouseX, mouseY, tooltip);
                } else {
                    render(g, pair.left(), x, y, w, mouseX, mouseY, tooltip);
                    render(g, pair.right(), x, y + height(pair.left(), w) + GAP, w, mouseX, mouseY, tooltip);
                }
            }
        }
    }

    /** Tables in a pair get the pair's full height, so both cards end on one line. */
    private static void renderStretched(GuiGraphicsExtractor g, Block block, int x, int y, int w, int h, int mouseX,
                                        int mouseY, Tooltip tooltip) {
        if (block instanceof Table table) {
            renderTable(g, table, x, y, w, h, mouseX, mouseY);
        } else if (block instanceof Note note) {
            renderNote(g, note, x, y, w, h);
        } else {
            render(g, block, x, y, w, mouseX, mouseY, tooltip);
        }
    }

    static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (Theme.style().cardBorders()) {
            RenderUtil.roundedRectWithBorder(g, x, y, w, h, Theme.CARD_RADIUS, Theme.CARD, Theme.BORDER);
        } else {
            RenderUtil.roundedRect(g, x, y, w, h, Theme.CARD_RADIUS, Theme.CARD);
        }
    }

    private static void renderKpis(GuiGraphicsExtractor g, KpiRow row, int x, int y, int w) {
        final int n = Math.max(1, row.kpis().size());
        final int cw = (w - (n - 1) * GAP) / n;
        for (int i = 0; i < row.kpis().size(); i++) {
            final Kpi kpi = row.kpis().get(i);
            final int cx = x + i * (cw + GAP);
            final int width = i == n - 1 ? x + w - cx : cw;
            card(g, cx, y, width, KPI_H);
            final int inner = width - 2 * PAD + 2;
            UiText.draw(g, UiText.ellipsize(kpi.label(), inner), cx + PAD - 1, y + 7, Theme.TEXT_MUTED);
            UiText.draw(g, UiText.ellipsize(kpi.value(), inner, UiText.Weight.DISPLAY), cx + PAD - 1, y + 19,
                    Theme.TEXT, UiText.Weight.DISPLAY);
            if (kpi.sub() != null) {
                UiText.draw(g, UiText.ellipsize(kpi.sub(), inner), cx + PAD - 1, y + 37, Theme.TEXT_FAINT);
            }
        }
    }

    private static void renderNote(GuiGraphicsExtractor g, Note note, int x, int y, int w, int h) {
        card(g, x, y, w, h);
        final int stripe = switch (note.kind()) {
            case LOCAL -> Theme.ACCENT;
            case WARNING -> Theme.DANGER;
            case INFO -> Theme.TEXT_FAINT;
        };
        RenderUtil.roundedRect(g, x + 4, y + 6, 2, h - 12, 1, stripe);
        UiText.draw(g, note.title(), x + PAD + 2, y + PAD - 1, Theme.TEXT, UiText.Weight.SEMIBOLD);
        int ly = y + PAD + TITLE_H - 3;
        for (FormattedCharSequence line : UiText.wrap(note.text(), w - 2 * PAD - 2)) {
            UiText.drawLine(g, line, x + PAD + 2, ly, Theme.TEXT_MUTED);
            ly += 10;
        }
    }

    // ------------------------------------------------------------------ table

    private static void renderTable(GuiGraphicsExtractor g, Table table, int x, int y, int w, int h, int mouseX,
                                    int mouseY) {
        card(g, x, y, w, h);
        UiText.draw(g, UiText.ellipsize(table.title(), w - 2 * PAD, UiText.Weight.SEMIBOLD), x + PAD, y + PAD - 1,
                Theme.TEXT, UiText.Weight.SEMIBOLD);
        final int cols = table.headers().size();
        final int[] widths = new int[cols];
        int fixed = 0;
        for (int c = 1; c < cols; c++) {
            int cw = UiText.width(table.headers().get(c));
            for (Row row : table.rows()) {
                if (c < row.cells().size()) {
                    cw = Math.max(cw, UiText.width(row.cells().get(c)));
                }
            }
            widths[c] = Math.min(cw + 10, 80);
            fixed += widths[c];
        }
        final int left = x + PAD;
        final int right = x + w - PAD;
        widths[0] = Math.max(20, right - left - fixed);
        int ry = y + PAD + TITLE_H - 2;
        drawCells(g, table.headers(), widths, left, ry, Theme.TEXT_FAINT, -1f, null);
        ry += ROW_H;
        RenderUtil.rect(g, left, ry - 3, right - left, 1, Theme.DIVIDER);
        if (table.rows().isEmpty()) {
            UiText.draw(g, table.emptyText(), left, ry + 1, Theme.TEXT_FAINT);
            return;
        }
        for (Row row : table.rows()) {
            final boolean hover = RenderUtil.inside(mouseX, mouseY, left - 3, ry - 1, right - left + 6, ROW_H);
            if (hover && row.share() > -2f) {
                RenderUtil.roundedRect(g, left - 3, ry - 2, right - left + 6, ROW_H, 3, Theme.HOVER_OVERLAY);
            }
            final int colour = row.share() <= -2f ? Theme.TEXT_FAINT : Theme.TEXT;
            drawCells(g, row.cells(), widths, left, ry, colour, row.share(), Theme.TEXT_MUTED);
            ry += ROW_H;
        }
    }

    private static void drawCells(GuiGraphicsExtractor g, List<String> cells, int[] widths, int left, int y,
                                  int firstColour, float share, @Nullable Integer otherColour) {
        int cx = left;
        for (int c = 0; c < widths.length && c < cells.size(); c++) {
            final String text = cells.get(c);
            if (c == 0) {
                if (share >= 0f) {
                    final int bw = Math.round(Math.min(1f, share) * (widths[0] - 6));
                    RenderUtil.roundedRect(g, cx - 2, y - 2, Math.max(2, bw), ROW_H - 1, 2, Theme.ACCENT_SOFT);
                }
                UiText.draw(g, UiText.ellipsize(text, widths[0] - 6), cx, y, firstColour);
            } else {
                UiText.drawRight(g, UiText.ellipsize(text, widths[c] - 4), cx + widths[c], y,
                        otherColour == null ? firstColour : otherColour);
            }
            cx += widths[c];
        }
    }

    // ------------------------------------------------------------------ chart

    private static void renderChart(GuiGraphicsExtractor g, Chart chart, int x, int y, int w, int mouseX, int mouseY,
                                    Tooltip tooltip) {
        final int h = chartHeight(chart, w);
        card(g, x, y, w, h);
        UiText.draw(g, chart.title(), x + PAD, y + PAD - 1, Theme.TEXT, UiText.Weight.SEMIBOLD);
        // legend: diverging charts name both colours; a hatch swatch for "not tracked"
        int lx = x + w - PAD;
        lx = legend(g, lx, y + PAD - 1, "not tracked", -1);
        if (chart.diverging()) {
            lx = legend(g, lx - 8, y + PAD - 1, chart.downLabel(), OUT_COLOUR);
            legend(g, lx - 8, y + PAD - 1, chart.upLabel(), Theme.ACCENT);
        }

        final List<Bar> bars = chart.bars();
        final int px = x + PAD + AXIS_W;
        final int py = y + PAD + TITLE_H;
        final int pw = w - 2 * PAD - AXIS_W;
        final int ph = PLOT_H;
        double maxUp = 0;
        double maxDown = 0;
        for (Bar bar : bars) {
            maxUp = Math.max(maxUp, bar.up());
            maxDown = Math.max(maxDown, bar.down());
        }
        final boolean empty = maxUp == 0 && maxDown == 0;
        if (empty) {
            maxUp = 1;
        }
        final int axisY = maxDown > 0 ? py + (int) Math.round(ph * (maxUp / (maxUp + maxDown))) : py + ph;
        final float slot = bars.isEmpty() ? pw : pw / (float) bars.size();

        // not tracked: hatched spans in every bucket's past part
        for (int i = 0; i < bars.size(); i++) {
            final Bar bar = bars.get(i);
            final float x0 = px + i * slot;
            for (int s = 0; s + 1 < bar.untracked().length; s += 2) {
                final int a = Math.round(x0 + bar.untracked()[s] * slot);
                final int b = Math.round(x0 + bar.untracked()[s + 1] * slot);
                hatch(g, a, py, b - a, ph);
            }
        }
        // grid: top, axis and bottom lines with their values
        RenderUtil.rect(g, px, py, pw, 1, RenderUtil.withAlpha(Theme.DIVIDER, 0.6f));
        RenderUtil.rect(g, px, axisY, pw, 1, Theme.DIVIDER);
        UiText.drawRight(g, empty ? "" : value(maxUp, chart.format()), px - 4, py - 3, Theme.TEXT_FAINT);
        UiText.drawRight(g, "0", px - 4, axisY - 4, Theme.TEXT_FAINT);
        if (maxDown > 0) {
            RenderUtil.rect(g, px, py + ph, pw, 1, RenderUtil.withAlpha(Theme.DIVIDER, 0.6f));
            UiText.drawRight(g, "-" + value(maxDown, chart.format()), px - 4, py + ph - 8, Theme.TEXT_FAINT);
        }

        int hovered = -1;
        if (RenderUtil.inside(mouseX, mouseY, px, py, pw, ph + 12) && !bars.isEmpty()) {
            hovered = Math.min(bars.size() - 1, (int) ((mouseX - px) / slot));
        }
        final int bw = Math.max(1, Math.round(slot * 0.68f));
        for (int i = 0; i < bars.size(); i++) {
            final Bar bar = bars.get(i);
            final int bx = Math.round(px + i * slot + (slot - bw) / 2f);
            if (i == hovered) {
                RenderUtil.rect(g, Math.round(px + i * slot), py, Math.max(1, Math.round(slot)), ph,
                        Theme.HOVER_OVERLAY);
            }
            if (bar.up() > 0) {
                final int bh = Math.max(1, (int) Math.round((axisY - py) * bar.up() / maxUp));
                RenderUtil.roundedRect(g, bx, axisY - bh, bw, bh, Math.min(2, bw / 2), Theme.ACCENT,
                        true, true, false, false);
            }
            if (bar.down() > 0) {
                final int bh = Math.max(1, (int) Math.round((py + ph - axisY) * bar.down() / maxDown));
                RenderUtil.roundedRect(g, bx, axisY + 1, bw, bh, Math.min(2, bw / 2),
                        chart.diverging() ? OUT_COLOUR : Theme.ACCENT, false, false, true, true);
            }
        }
        // x labels, thinned out so they never overlap
        if (!bars.isEmpty()) {
            final int labelW = UiText.width(bars.getFirst().label()) + 8;
            final int every = Math.max(1, (int) Math.ceil(labelW / slot));
            for (int i = 0; i < bars.size(); i += every) {
                final int cx = Math.round(px + i * slot + slot / 2f);
                UiText.drawCentered(g, bars.get(i).label(), cx, py + ph + 4, Theme.TEXT_FAINT);
            }
        }
        if (chart.note() != null) {
            int ny = py + ph + 16;
            for (FormattedCharSequence line : UiText.wrap(chart.note(), w - 2 * PAD)) {
                UiText.drawLine(g, line, x + PAD, ny, Theme.TEXT_FAINT);
                ny += 10;
            }
        }
        if (hovered >= 0) {
            tooltip.set(mouseX, mouseY, tooltipLines(bars.get(hovered), chart));
        }
    }

    private static List<String> tooltipLines(Bar bar, Chart chart) {
        final List<String> lines = new ArrayList<>();
        lines.add(bar.tooltipLabel());
        final float tracked = bar.trackedShare();
        if (bar.future() <= 0f) {
            lines.add("In the future");
            return lines;
        }
        if (tracked <= 0f && !bar.hasData()) {
            lines.add("Not tracked");
            return lines;
        }
        if (chart.diverging()) {
            lines.add(chart.upLabel() + ": " + value(bar.up(), chart.format()));
            lines.add(chart.downLabel() + ": " + value(bar.down(), chart.format()));
            lines.add("Net: " + Format.signedCoins(bar.up() - bar.down()));
        } else {
            lines.add(value(bar.up() - bar.down(), chart.format()));
        }
        if (tracked < 0.995f) {
            lines.add(Format.percent(tracked) + " tracked");
        }
        return lines;
    }

    private static String value(double v, ValueFormat format) {
        return switch (format) {
            case COINS -> Format.compact(v);
            case DURATION -> Format.duration(Math.round(v));
            case COUNT -> Format.compact(Math.round(v));
        };
    }

    /** A legend entry ending at {@code right}; colour -1 = the hatch swatch. Returns its left edge. */
    private static int legend(GuiGraphicsExtractor g, int right, int y, String label, int colour) {
        final int tw = UiText.width(label);
        final int sx = right - tw - 10;
        if (colour == -1) {
            hatch(g, sx, y, 7, 7);
        } else {
            RenderUtil.roundedRect(g, sx, y, 7, 7, 2, colour);
        }
        UiText.draw(g, label, sx + 10, y, Theme.TEXT_MUTED);
        return sx;
    }

    /** The "not tracked" texture: a faint fill with thin vertical stripes (one fill per stripe, so it stays cheap). */
    static void hatch(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        RenderUtil.rect(g, x, y, w, h, RenderUtil.withAlpha(Theme.TEXT_FAINT, 0.08f));
        final int stripe = RenderUtil.withAlpha(Theme.TEXT_FAINT, 0.25f);
        // stripes on a fixed 4 px screen grid, so neighbouring spans line up
        for (int sx = x + Math.floorMod(-x, 4); sx < x + w; sx += 4) {
            g.fill(sx, y, sx + 1, y + h, stripe);
        }
    }
}
