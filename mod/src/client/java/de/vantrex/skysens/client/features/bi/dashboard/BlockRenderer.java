package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Bar;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Breakdown;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Choice;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Footnote;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Layer;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Line;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.LineChart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Footnote;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Heading;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Pair;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Skeleton;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Slice;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.StackedChart;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.ValueFormat;
import de.vantrex.skysens.client.ui.render.LinePlot;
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
    static final int OUT_COLOUR = 0xFFE0804A;
    private static final int BREAKDOWN_BAR_H = 10;
    private static final int CHIPS_H = 18;
    private static final int HEADING_H = 14;
    private static final int CHOICE_BTN_H = 18;
    private static final int CHOICE_GAP = 4;
    /**
     * Categorical colours of breakdown parts and extra lines, in this fixed order (validated for colour-blind
     * separation of neighbours on a dark surface). The tail is folded into "Other" ({@link #OTHER_COLOUR}).
     */
    static final int[] PALETTE = {0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23,
            0xFF9887EF, 0xFFEB6263};
    static final int OTHER_COLOUR = 0xFF7A7F87;
    /** Label of the folded tail of a breakdown. */
    static final String OTHER = "Other";

    /** A clickable area a block drew (chips); the screen turns them into hits. */
    record Click(int x, int y, int w, int h, Runnable action) {
    }

    /**
     * Lines to show next to the mouse, drawn by the screen above everything else, and the clickable areas of this
     * frame's blocks.
     */
    static final class Tooltip {
        final List<String> lines = new ArrayList<>();
        final List<Click> clicks = new ArrayList<>();
        int x;
        int y;
        /** The area the tooltip should stay inside (the plot it belongs to), or width 0 for the whole screen. */
        int areaX;
        int areaY;
        int areaW;
        int areaH;

        void clear() {
            lines.clear();
            clicks.clear();
        }

        void set(int x, int y, List<String> lines) {
            set(x, y, lines, 0, 0, 0, 0);
        }

        /** As above, kept inside the given area so it never covers the card's title or legend. */
        void set(int x, int y, List<String> lines, int areaX, int areaY, int areaW, int areaH) {
            this.x = x;
            this.y = y;
            this.areaX = areaX;
            this.areaY = areaY;
            this.areaW = areaW;
            this.areaH = areaH;
            this.lines.clear();
            this.lines.addAll(lines);
        }
    }

    private static final int HATCH_STEP = 7;
    private static final float HATCH_ALPHA = 0.28f;

    private BlockRenderer() {
    }

    // ------------------------------------------------------------------ measuring

    static int height(Block block, int w) {
        return switch (block) {
            case KpiRow row -> KPI_H;
            case Chart chart -> chartHeight(chart.note(), w);
            case LineChart chart -> chartHeight(chart.note(), w);
            case StackedChart chart -> chartHeight(chart.note(), w);
            case Breakdown breakdown -> PAD + TITLE_H + BREAKDOWN_BAR_H + 6
                    + Math.max(1, breakdown.slices().size()) * ROW_H + PAD - 4;
            case Chips chips -> CHIPS_H;
            case Heading heading -> HEADING_H;
            case Footnote footnote -> UiText.wrap(footnote.text(), w - 2 * PAD).size() * 10;
            case Table table -> TITLE_H + PAD + ROW_H + Math.max(1, table.rows().size()) * ROW_H + PAD - 2;
            case Note note -> PAD + TITLE_H + UiText.wrap(note.text(), w - 2 * PAD).size() * 10 + PAD - 4;
            case Skeleton skeleton -> skeleton.kpis() ? KPI_H : PAD + TITLE_H + skeleton.rows() * ROW_H + PAD - 2;
            case Choice choice -> {
                final List<int[]> buttons = choiceButtons(choice, w);
                final int[] last = buttons.get(buttons.size() - 1);
                yield last[1] + CHOICE_BTN_H + PAD;
            }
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

    private static int chartHeight(@Nullable String note, int w) {
        int h = PAD + TITLE_H + PLOT_H + 14;
        if (note != null) {
            h += UiText.wrap(note, w - 2 * PAD).size() * 10;
        }
        return h + PAD - 4;
    }

    // ------------------------------------------------------------------ drawing

    static void render(GuiGraphicsExtractor g, Block block, int x, int y, int w, int mouseX, int mouseY,
                       Tooltip tooltip) {
        switch (block) {
            case KpiRow row -> renderKpis(g, row, x, y, w);
            case Chart chart -> renderChart(g, chart, x, y, w, mouseX, mouseY, tooltip);
            case LineChart chart -> renderLineChart(g, chart, x, y, w, mouseX, mouseY, tooltip);
            case StackedChart chart -> renderStackedChart(g, chart, x, y, w, mouseX, mouseY, tooltip);
            case Breakdown breakdown -> renderBreakdown(g, breakdown, x, y, w, height(breakdown, w), mouseX, mouseY,
                    tooltip);
            case Chips chips -> renderChips(g, chips, x, y, w, mouseX, mouseY, tooltip);
            case Heading heading -> renderHeading(g, heading, x, y, w);
            case Footnote footnote -> renderFootnote(g, footnote, x, y, w);
            case Choice choice -> renderChoice(g, choice, x, y, w, mouseX, mouseY, tooltip);
            case Table table -> renderTable(g, table, x, y, w, height(table, w), mouseX, mouseY);
            case Note note -> renderNote(g, note, x, y, w, height(note, w));
            case Skeleton skeleton -> renderSkeleton(g, skeleton, x, y, w);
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
        } else if (block instanceof Breakdown breakdown) {
            renderBreakdown(g, breakdown, x, y, w, h, mouseX, mouseY, tooltip);
        } else {
            render(g, block, x, y, w, mouseX, mouseY, tooltip);
        }
    }

    private static void renderFootnote(GuiGraphicsExtractor g, Footnote footnote, int x, int y, int w) {
        int ly = y;
        for (FormattedCharSequence line : UiText.wrap(footnote.text(), w - 2 * PAD)) {
            UiText.drawLine(g, line, x + PAD, ly, Theme.TEXT_FAINT);
            ly += 10;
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

    /** Grey bars whose brightness pulses (about 1.2 s per cycle), each row a little later than the one above. */
    private static void renderSkeleton(GuiGraphicsExtractor g, Skeleton skeleton, int x, int y, int w) {
        final long now = System.currentTimeMillis();
        if (skeleton.kpis()) {
            final int n = Math.max(1, skeleton.rows());
            final int cw = (w - (n - 1) * GAP) / n;
            for (int i = 0; i < n; i++) {
                final int cx = x + i * (cw + GAP);
                final int width = i == n - 1 ? x + w - cx : cw;
                card(g, cx, y, width, KPI_H);
                RenderUtil.roundedRect(g, cx + PAD - 1, y + 8, Math.min(60, width - 2 * PAD), 6, 2, pulse(now, i));
                RenderUtil.roundedRect(g, cx + PAD - 1, y + 21, Math.min(90, width - 2 * PAD), 12, 3,
                        pulse(now, i + 1));
            }
            return;
        }
        final int h = height(skeleton, w);
        card(g, x, y, w, h);
        UiText.draw(g, UiText.ellipsize(skeleton.title(), w - 2 * PAD, UiText.Weight.SEMIBOLD), x + PAD, y + PAD - 1,
                Theme.TEXT, UiText.Weight.SEMIBOLD);
        final int inner = w - 2 * PAD;
        for (int i = 0; i < skeleton.rows(); i++) {
            final int ry = y + PAD + TITLE_H - 2 + i * ROW_H;
            // varying widths, so it reads as text and numbers, not as one block
            final int nameW = inner * (40 + (i * 37) % 25) / 100;
            RenderUtil.roundedRect(g, x + PAD, ry + 2, nameW, 6, 2, pulse(now, i));
            final int valueW = Math.min(50, inner / 5);
            RenderUtil.roundedRect(g, x + w - PAD - valueW, ry + 2, valueW, 6, 2, pulse(now, i));
        }
    }

    private static int pulse(long now, int offset) {
        final double phase = ((now + offset * 120L) % 1200L) / 1200.0;
        final double t = 0.5 - 0.5 * Math.cos(phase * 2 * Math.PI);
        final int alpha = (int) (0x30 + t * 0x38);
        return (alpha << 24) | (Theme.TEXT_FAINT & 0x00FFFFFF);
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

    // ------------------------------------------------------------------ choice

    /** {@code {x, y, width}} of every button of a choice card, relative to the card. */
    private static List<int[]> choiceButtons(Choice choice, int w) {
        final int left = PAD + 2;
        final int max = w - left - PAD;
        final List<int[]> buttons = new ArrayList<>(choice.choices().size());
        int bx = left;
        int by = PAD + TITLE_H - 3 + UiText.wrap(choice.text(), w - 2 * PAD - 2).size() * 10 + CHOICE_GAP;
        for (Chip chip : choice.choices()) {
            final int bw = Math.min(max, Math.max(60, UiText.width(chip.label()) + 20));
            if (bx > left && bx + bw > w - PAD) {
                bx = left;
                by += CHOICE_BTN_H + CHOICE_GAP;
            }
            buttons.add(new int[] {bx, by, bw});
            bx += bw + CHOICE_GAP;
        }
        return buttons;
    }

    private static void renderChoice(GuiGraphicsExtractor g, Choice choice, int x, int y, int w, int mouseX,
                                     int mouseY, Tooltip tooltip) {
        renderNote(g, new Note(choice.title(), choice.text(), NoteKind.INFO), x, y, w, height(choice, w));
        final List<int[]> buttons = choiceButtons(choice, w);
        for (int i = 0; i < buttons.size(); i++) {
            final Chip chip = choice.choices().get(i);
            final int bx = x + buttons.get(i)[0];
            final int by = y + buttons.get(i)[1];
            final int bw = buttons.get(i)[2];
            final boolean hover = RenderUtil.inside(mouseX, mouseY, bx, by, bw, CHOICE_BTN_H);
            final int text = RenderUtil.neutralButton(g, bx, by, bw, CHOICE_BTN_H, 5, hover);
            UiText.drawCentered(g, UiText.ellipsize(chip.label(), bw - 10), bx + bw / 2,
                    by + (CHOICE_BTN_H - UiText.lineHeight()) / 2 + 1, text);
            tooltip.clicks.add(new Click(bx, by, bw, CHOICE_BTN_H, chip.action()));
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
        final int h = chartHeight(chart.note(), w);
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
            tooltip.set(mouseX, mouseY, tooltipLines(bars.get(hovered), chart), px, py, pw, ph);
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

    // ------------------------------------------------------------------ stacked chart

    private static void renderStackedChart(GuiGraphicsExtractor g, StackedChart chart, int x, int y, int w,
                                           int mouseX, int mouseY, Tooltip tooltip) {
        final int h = chartHeight(chart.note(), w);
        card(g, x, y, w, h);
        UiText.draw(g, chart.title(), x + PAD, y + PAD - 1, Theme.TEXT, UiText.Weight.SEMIBOLD);
        int lx = x + w - PAD;
        lx = legend(g, lx, y + PAD - 1, "no reading yet", -1);
        for (int i = chart.layers().size() - 1; i >= 0; i--) {
            final Layer layer = chart.layers().get(i);
            if (lx - UiText.width(layer.label()) - 18 < x + PAD + UiText.width(chart.title()) + 12) {
                break; // no room: the tooltip names every layer
            }
            lx = legend(g, lx - 8, y + PAD - 1, layer.label(), layer.colour());
        }
        final List<Bar> bars = chart.grid();
        final int px = x + PAD + AXIS_W;
        final int py = y + PAD + TITLE_H;
        final int pw = w - 2 * PAD - AXIS_W;
        final int ph = PLOT_H;
        final int axisY = py + ph;
        double max = 0;
        for (int b = 0; b < bars.size(); b++) {
            max = Math.max(max, stackTotal(chart, b));
        }
        final boolean empty = max <= 0;
        if (empty) {
            max = 1;
        }
        final float slot = bars.isEmpty() ? pw : pw / (float) bars.size();
        for (int i = 0; i < bars.size(); i++) {
            final Bar bar = bars.get(i);
            final float x0 = px + i * slot;
            for (int s = 0; s + 1 < bar.untracked().length; s += 2) {
                final int a = Math.round(x0 + bar.untracked()[s] * slot);
                final int b = Math.round(x0 + bar.untracked()[s + 1] * slot);
                hatch(g, a, py, b - a, ph);
            }
        }
        RenderUtil.rect(g, px, py, pw, 1, RenderUtil.withAlpha(Theme.DIVIDER, 0.6f));
        RenderUtil.rect(g, px, axisY, pw, 1, Theme.DIVIDER);
        UiText.drawRight(g, empty ? "" : value(max, chart.format()), px - 4, py - 3, Theme.TEXT_FAINT);
        UiText.drawRight(g, "0", px - 4, axisY - 4, Theme.TEXT_FAINT);
        int hovered = -1;
        if (RenderUtil.inside(mouseX, mouseY, px, py, pw, ph + 12) && !bars.isEmpty()) {
            hovered = Math.min(bars.size() - 1, (int) ((mouseX - px) / slot));
        }
        final int bw = Math.max(1, Math.round(slot * 0.68f));
        for (int i = 0; i < bars.size(); i++) {
            final int bx = Math.round(px + i * slot + (slot - bw) / 2f);
            if (i == hovered) {
                RenderUtil.rect(g, Math.round(px + i * slot), py, Math.max(1, Math.round(slot)), ph,
                        Theme.HOVER_OVERLAY);
            }
            double below = 0;
            for (int l = 0; l < chart.layers().size(); l++) {
                final double v = layerValue(chart, l, i);
                if (v <= 0) {
                    continue;
                }
                final int y0 = axisY - (int) Math.round(ph * below / max);
                final int y1 = axisY - (int) Math.round(ph * (below + v) / max);
                below += v;
                if (y0 > y1) {
                    RenderUtil.rect(g, bx, y1, bw, y0 - y1, chart.layers().get(l).colour());
                }
            }
        }
        if (!bars.isEmpty()) {
            final int labelW = UiText.width(bars.getFirst().label()) + 8;
            final int every = Math.max(1, (int) Math.ceil(labelW / slot));
            for (int i = 0; i < bars.size(); i += every) {
                UiText.drawCentered(g, bars.get(i).label(), Math.round(px + i * slot + slot / 2f), py + ph + 4,
                        Theme.TEXT_FAINT);
            }
        }
        if (empty) {
            UiText.drawCentered(g, chart.empty(), px + pw / 2, py + ph / 2 - 4, Theme.TEXT_FAINT);
        }
        if (chart.note() != null) {
            int ny = py + ph + 16;
            for (FormattedCharSequence line : UiText.wrap(chart.note(), w - 2 * PAD)) {
                UiText.drawLine(g, line, x + PAD, ny, Theme.TEXT_FAINT);
                ny += 10;
            }
        }
        if (hovered >= 0) {
            final Bar bar = bars.get(hovered);
            final List<String> lines = new ArrayList<>();
            lines.add(bar.tooltipLabel());
            if (bar.future() <= 0f) {
                lines.add("In the future");
            } else if (!bar.hasData()) {
                lines.add("No reading yet");
            } else {
                lines.add("Total: " + value(stackTotal(chart, hovered), chart.format()));
                for (int l = chart.layers().size() - 1; l >= 0; l--) {
                    final double v = layerValue(chart, l, hovered);
                    if (v > 0) {
                        lines.add(chart.layers().get(l).label() + ": " + value(v, chart.format()));
                    }
                }
            }
            tooltip.set(mouseX, mouseY, lines, px, py, pw, ph);
        }
    }

    private static double layerValue(StackedChart chart, int layer, int bucket) {
        final double v = chart.values()[layer][bucket];
        return Double.isNaN(v) ? 0 : v;
    }

    private static double stackTotal(StackedChart chart, int bucket) {
        double sum = 0;
        for (int l = 0; l < chart.layers().size(); l++) {
            sum += Math.max(0, layerValue(chart, l, bucket));
        }
        return sum;
    }

    // ------------------------------------------------------------------ line chart

    private static void renderLineChart(GuiGraphicsExtractor g, LineChart chart, int x, int y, int w, int mouseX,
                                        int mouseY, Tooltip tooltip) {
        final int h = chartHeight(chart.note(), w);
        card(g, x, y, w, h);
        UiText.draw(g, chart.title(), x + PAD, y + PAD - 1, Theme.TEXT, UiText.Weight.SEMIBOLD);
        int lx = legend(g, x + w - PAD, y + PAD - 1, "not tracked", -1);
        if (chart.lines().size() > 1) {
            // one line is named by the title; several get a legend, and the tooltip names each value
            for (int i = chart.lines().size() - 1; i >= 0; i--) {
                lx = legend(g, lx - 8, y + PAD - 1, chart.lines().get(i).label(), chart.lines().get(i).colour());
            }
        }
        final List<Bar> grid = chart.grid();
        final int px = x + PAD + AXIS_W;
        final int py = y + PAD + TITLE_H;
        final int pw = w - 2 * PAD - AXIS_W;
        final int ph = PLOT_H;
        final float slot = grid.isEmpty() ? pw : pw / (float) grid.size();
        for (int i = 0; i < grid.size(); i++) {
            final Bar bar = grid.get(i);
            final float x0 = px + i * slot;
            for (int s = 0; s + 1 < bar.untracked().length; s += 2) {
                final int a = Math.round(x0 + bar.untracked()[s] * slot);
                final int b = Math.round(x0 + bar.untracked()[s + 1] * slot);
                hatch(g, a, py, b - a, ph);
            }
        }
        final double[] scale = scale(chart.lines(), chart.zeroBased());
        final boolean empty = Double.isNaN(scale[0]);
        final double min = empty ? 0 : scale[0];
        final double max = empty ? 1 : scale[1];
        final double span = max - min;
        final java.util.function.DoubleToIntFunction yOf = v -> py + ph - (int) Math.round((v - min) / span * ph);

        RenderUtil.rect(g, px, py, pw, 1, RenderUtil.withAlpha(Theme.DIVIDER, 0.6f));
        RenderUtil.rect(g, px, py + ph, pw, 1, RenderUtil.withAlpha(Theme.DIVIDER, 0.6f));
        UiText.drawRight(g, empty ? "" : value(max, chart.format()), px - 4, py - 3, Theme.TEXT_FAINT);
        UiText.drawRight(g, empty ? "" : value(min, chart.format()), px - 4, py + ph - 8, Theme.TEXT_FAINT);
        if (min < 0 && max > 0) {
            final int zy = yOf.applyAsInt(0);
            RenderUtil.rect(g, px, zy, pw, 1, Theme.DIVIDER);
            UiText.drawRight(g, "0", px - 4, zy - 4, Theme.TEXT_FAINT);
        }
        if (empty) {
            UiText.drawCentered(g, chart.empty(), px + pw / 2, py + ph / 2 - 4, Theme.TEXT_FAINT);
        }

        int hovered = -1;
        if (RenderUtil.inside(mouseX, mouseY, px, py, pw, ph + 12) && !grid.isEmpty()) {
            hovered = Math.min(grid.size() - 1, (int) ((mouseX - px) / slot));
            RenderUtil.rect(g, Math.round(px + hovered * slot + slot / 2f), py, 1, ph,
                    RenderUtil.withAlpha(Theme.TEXT_FAINT, 0.5f));
        }
        // the area under a single line is filled down to 0 (or the bottom when 0 is not on the axis)
        final int base = min <= 0 && max >= 0 ? yOf.applyAsInt(0) : max < 0 ? py : py + ph;
        final boolean area = chart.lines().size() == 1;
        for (Line line : chart.lines()) {
            drawLine(g, line, grid.size(), i -> Math.round(px + i * slot + slot / 2f), yOf,
                    area ? base : Integer.MIN_VALUE, hovered);
        }
        if (!grid.isEmpty()) {
            final int labelW = UiText.width(grid.getFirst().label()) + 8;
            final int every = Math.max(1, (int) Math.ceil(labelW / slot));
            for (int i = 0; i < grid.size(); i += every) {
                final int cx = Math.round(px + i * slot + slot / 2f);
                UiText.drawCentered(g, grid.get(i).label(), cx, py + ph + 4, Theme.TEXT_FAINT);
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
            tooltip.set(mouseX, mouseY, lineTooltip(chart, hovered), px, py, pw, ph);
        }
    }

    /**
     * {@code [min, max]} of the value axis over all finite values of the lines, {@code [NaN, NaN]} if there is none.
     * {@code zeroBased}: 0 is always on the axis; else the values get a little room above and below.
     */
    static double[] scale(List<Line> lines, boolean zeroBased) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (Line line : lines) {
            for (double v : line.values()) {
                if (Double.isFinite(v)) {
                    min = Math.min(min, v);
                    max = Math.max(max, v);
                }
            }
        }
        if (min > max) {
            return new double[]{Double.NaN, Double.NaN};
        }
        if (zeroBased) {
            min = Math.min(0, min);
            max = Math.max(0, max);
        }
        if (max - min < 1e-9) {
            final double pad = Math.max(1, Math.abs(max) * 0.05);
            return new double[]{zeroBased && min >= 0 ? min : min - pad, max + pad};
        }
        if (!zeroBased) {
            final double pad = (max - min) * 0.08;
            return new double[]{min - pad, max + pad};
        }
        return new double[]{min, max};
    }

    /**
     * One line through the finite values (bucket {@code i} at x {@code xOf(i)}); a non-finite value is a gap, a point
     * between two gaps a small square. {@code base}: see {@link LinePlot#segment}.
     * {@code hovered}: the bucket to mark, or -1.
     */
    static void drawLine(GuiGraphicsExtractor g, Line line, int buckets, java.util.function.IntUnaryOperator xOf,
                         java.util.function.DoubleToIntFunction yOf, int base, int hovered) {
        final double[] v = line.values();
        final int n = Math.min(v.length, buckets);
        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(v[i])) {
                continue;
            }
            final int cx = xOf.applyAsInt(i);
            final int cy = yOf.applyAsInt(v[i]);
            final boolean next = i + 1 < n && Double.isFinite(v[i + 1]);
            final boolean prev = i > 0 && Double.isFinite(v[i - 1]);
            if (next) {
                LinePlot.segment(g, cx, cy, xOf.applyAsInt(i + 1), yOf.applyAsInt(v[i + 1]), line.colour(), base);
            } else if (!prev) {
                RenderUtil.rect(g, cx - 1, cy - 1, 3, 3, line.colour());
            }
            if (i == hovered) {
                RenderUtil.rect(g, cx - 2, cy - 2, 5, 5, Theme.CARD);
                RenderUtil.rect(g, cx - 1, cy - 1, 3, 3, line.colour());
            }
        }
    }

    private static List<String> lineTooltip(LineChart chart, int index) {
        final Bar bar = chart.grid().get(index);
        final List<String> lines = new ArrayList<>();
        lines.add(bar.tooltipLabel());
        if (bar.future() <= 0f) {
            lines.add("In the future");
            return lines;
        }
        final float tracked = bar.trackedShare();
        for (Line line : chart.lines()) {
            final double v = index < line.values().length ? line.values()[index] : Double.NaN;
            final String text = Double.isFinite(v) ? value(v, chart.format())
                    : tracked <= 0f ? "not tracked" : "no data";
            lines.add(chart.lines().size() > 1 ? line.label() + ": " + text : text);
        }
        if (tracked > 0f && tracked < 0.995f) {
            lines.add(Format.percent(tracked) + " tracked");
        }
        return lines;
    }

    // ------------------------------------------------------------------ breakdown

    /** Colour of part {@code i} of a breakdown. */
    static int sliceColour(Slice slice, int i) {
        return OTHER.equals(slice.label()) || i >= PALETTE.length ? OTHER_COLOUR : PALETTE[i];
    }

    private static void renderBreakdown(GuiGraphicsExtractor g, Breakdown breakdown, int x, int y, int w, int h,
                                        int mouseX, int mouseY, Tooltip tooltip) {
        card(g, x, y, w, h);
        UiText.draw(g, UiText.ellipsize(breakdown.title(), w - 2 * PAD, UiText.Weight.SEMIBOLD), x + PAD, y + PAD - 1,
                Theme.TEXT, UiText.Weight.SEMIBOLD);
        final List<Slice> slices = breakdown.slices();
        final int left = x + PAD;
        final int right = x + w - PAD;
        final int bw = right - left;
        final int by = y + PAD + TITLE_H - 2;
        double total = 0;
        for (Slice slice : slices) {
            total += Math.max(0, slice.value());
        }
        if (slices.isEmpty() || total <= 0) {
            RenderUtil.roundedRect(g, left, by, bw, BREAKDOWN_BAR_H, 3, Theme.TRACK);
            UiText.draw(g, breakdown.empty(), left, by + BREAKDOWN_BAR_H + 6, Theme.TEXT_FAINT);
            return;
        }
        final int[] starts = new int[slices.size() + 1];
        double acc = 0;
        for (int i = 0; i < slices.size(); i++) {
            starts[i] = left + (int) Math.round(bw * acc / total);
            acc += Math.max(0, slices.get(i).value());
        }
        starts[slices.size()] = right;
        // the hovered part: on the bar or on its legend row
        int hovered = -1;
        if (RenderUtil.inside(mouseX, mouseY, left, by - 2, bw, BREAKDOWN_BAR_H + 4)) {
            for (int i = 0; i < slices.size(); i++) {
                if (mouseX >= starts[i] && mouseX < starts[i + 1]) {
                    hovered = i;
                }
            }
        }
        final int ly0 = by + BREAKDOWN_BAR_H + 6;
        if (hovered < 0 && RenderUtil.inside(mouseX, mouseY, left - 3, ly0 - 2, bw + 6, slices.size() * ROW_H)) {
            hovered = Math.min(slices.size() - 1, (mouseY - ly0 + 2) / ROW_H);
        }
        for (int i = 0; i < slices.size(); i++) {
            // a 1 px gap in the card colour between parts
            final int sw = starts[i + 1] - starts[i] - (i + 1 < slices.size() ? 1 : 0);
            if (sw <= 0) {
                continue;
            }
            final boolean first = i == 0;
            final boolean last = i + 1 == slices.size();
            int colour = sliceColour(slices.get(i), i);
            if (hovered >= 0 && hovered != i) {
                colour = RenderUtil.withAlpha(colour, 0.45f);
            }
            RenderUtil.roundedRect(g, starts[i], by, sw, BREAKDOWN_BAR_H, Math.min(3, sw / 2), colour, first, last,
                    first, last);
        }
        final int shareW = UiText.width("100%") + 8;
        int valueW = 0;
        for (Slice slice : slices) {
            valueW = Math.max(valueW, UiText.width(value(slice.value(), breakdown.format())));
        }
        valueW += 8;
        int ly = ly0;
        for (int i = 0; i < slices.size(); i++) {
            final Slice slice = slices.get(i);
            if (i == hovered) {
                RenderUtil.roundedRect(g, left - 3, ly - 2, bw + 6, ROW_H, 3, Theme.HOVER_OVERLAY);
            }
            RenderUtil.roundedRect(g, left, ly, 7, 7, 2, sliceColour(slice, i));
            UiText.draw(g, UiText.ellipsize(slice.label(), bw - 12 - valueW - shareW), left + 11, ly, Theme.TEXT);
            UiText.drawRight(g, value(slice.value(), breakdown.format()), right - shareW, ly, Theme.TEXT_MUTED);
            UiText.drawRight(g, Format.percent(Math.max(0, slice.value()) / total), right, ly, Theme.TEXT_FAINT);
            ly += ROW_H;
        }
        if (hovered >= 0) {
            final Slice slice = slices.get(hovered);
            final List<String> lines = new ArrayList<>();
            lines.add(slice.label());
            lines.add(value(slice.value(), breakdown.format()) + " (" + Format.percent(Math.max(0, slice.value())
                    / total) + ")");
            if (!slice.detail().isEmpty()) {
                lines.add(slice.detail());
            }
            // below the title: the bar and the legend rows
            tooltip.set(mouseX, mouseY, lines, x, by, w, y + h - by);
        }
    }

    // ------------------------------------------------------------------ heading

    private static void renderHeading(GuiGraphicsExtractor g, Heading heading, int x, int y, int w) {
        UiText.draw(g, heading.title(), x + 2, y + 3, Theme.TEXT_MUTED, UiText.Weight.SEMIBOLD);
        final int lx = x + 2 + UiText.width(heading.title()) + 8;
        if (lx < x + w) {
            RenderUtil.roundedRect(g, lx, y + 7, x + w - lx, 1, 0, Theme.BORDER);
        }
    }

    // ------------------------------------------------------------------ chips

    private static void renderChips(GuiGraphicsExtractor g, Chips chips, int x, int y, int w, int mouseX, int mouseY,
                                    Tooltip tooltip) {
        int cx = x;
        if (!chips.label().isEmpty()) {
            UiText.draw(g, chips.label(), cx, y + 5, Theme.TEXT_MUTED);
            cx += UiText.width(chips.label()) + 8;
        }
        for (Chip chip : chips.chips()) {
            final int cw = UiText.width(chip.label()) + 14;
            if (cx + cw > x + w) {
                break;
            }
            final boolean hover = RenderUtil.inside(mouseX, mouseY, cx, y + 1, cw, CHIPS_H - 2);
            final int bg = chip.selected() ? Theme.ACCENT_SOFT : hover ? Theme.CARD_HOVER : Theme.CARD;
            RenderUtil.roundedRect(g, cx, y + 1, cw, CHIPS_H - 2, 7, bg);
            UiText.draw(g, chip.label(), cx + 7, y + 5, chip.selected() ? Theme.TEXT : Theme.TEXT_MUTED);
            if (!chip.selected()) {
                tooltip.clicks.add(new Click(cx, y + 1, cw, CHIPS_H - 2, chip.action()));
            }
            cx += cw + 4;
        }
    }

    static String value(double v, ValueFormat format) {
        return switch (format) {
            case COINS -> Format.compact(v);
            case DURATION -> Format.duration(Math.round(v));
            case COUNT -> Format.compact(Math.round(v));
            case DECIMAL -> Math.abs(v) >= 100 ? Format.compact(v) : String.format(java.util.Locale.ROOT, "%.2f", v);
        };
    }

    /** A legend entry ending at {@code right}; colour -1 = the hatch swatch. Returns its left edge. */
    private static int legend(GuiGraphicsExtractor g, int right, int y, String label, int colour) {
        final int tw = UiText.width(label);
        final int sx = right - tw - 10;
        if (colour == -1) {
            hatchSwatch(g, sx, y);
        } else {
            RenderUtil.roundedRect(g, sx, y, 7, 7, 2, colour);
        }
        UiText.draw(g, label, sx + 10, y, Theme.TEXT_MUTED);
        return sx;
    }

    /**
     * The "not tracked" texture: sparse, faint diagonal lines on the card, so it reads as background and not as bars.
     * One rotated fill per line, so it stays cheap.
     */
    static void hatch(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        diagonals(g, x, y, w, h, HATCH_STEP, RenderUtil.withAlpha(Theme.TEXT_FAINT, HATCH_ALPHA));
    }

    /** The legend symbol of {@link #hatch}: the same lines, denser and stronger inside a frame. */
    private static void hatchSwatch(GuiGraphicsExtractor g, int x, int y) {
        diagonals(g, x, y, 7, 7, 3, Theme.TEXT_MUTED);
        final int frame = Theme.TEXT_MUTED;
        RenderUtil.rect(g, x, y, 7, 1, frame);
        RenderUtil.rect(g, x, y + 6, 7, 1, frame);
        RenderUtil.rect(g, x, y, 1, 7, frame);
        RenderUtil.rect(g, x + 6, y, 1, 7, frame);
    }

    /** Lines at 45 degrees (rising), {@code step} pixels apart horizontally, clipped to the rectangle. */
    private static void diagonals(GuiGraphicsExtractor g, int x, int y, int w, int h, int step, int argb) {
        RenderUtil.scissor(g, x, y, w, h);
        // long enough to cross the rectangle's height under 45 degrees
        final int length = (int) Math.ceil(h * Math.sqrt(2)) + 1;
        // anchored to a screen grid, so the lines of neighbouring spans continue each other
        final int first = x - h;
        for (int bx = first + Math.floorMod(-(first + y + h), step); bx < x + w; bx += step) {
            g.pose().pushMatrix();
            g.pose().translate(bx, y + h);
            g.pose().rotate((float) (-3 * Math.PI / 4));
            g.fill(0, 0, 1, length, argb);
            g.pose().popMatrix();
        }
        RenderUtil.unscissor(g);
    }
}
