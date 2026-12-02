package de.vantrex.skysens.client.features.bi.session;

import de.vantrex.skysens.client.ui.render.LinePlot;
import de.vantrex.skysens.client.util.NumberUtil;
import de.vantrex.skysens.client.util.TimeUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Draws the session graph card: profit (and per active hour) with a line of the session's profit, and optionally
 * the purse with its own line below (two graphs, never two scales on one). Unscaled, top left corner at 0, 0.
 */
final class SessionGraphHud {

    static final int WIDTH = 170;
    private static final int PADDING = 4;
    private static final int LINE_HEIGHT = 10;
    private static final int PROFIT_GRAPH_H = 34;
    private static final int PURSE_GRAPH_H = 24;
    private static final int BACKGROUND = 0x80000000;
    private static final int PLOT_BACKGROUND = 0x30000000;
    private static final int GRID = 0x40FFFFFF;
    private static final int PROFIT_COLOUR = 0xFF4CC38A;
    private static final int LOSS_COLOUR = 0xFFEB6263;
    private static final int PURSE_COLOUR = 0xFFD28E05;

    private SessionGraphHud() {
    }

    static int height(boolean purse) {
        int h = PADDING + 2 * LINE_HEIGHT + PROFIT_GRAPH_H + PADDING;
        if (purse) {
            h += 3 + LINE_HEIGHT + PURSE_GRAPH_H;
        }
        return h;
    }

    /** What the card shows; built from the timeline (or sample data for the HUD editor). */
    record View(List<SessionTimeline.Point> points, double profit, double perHour, double purse, long sessionMs,
                long activeMs) {
    }

    static void draw(@NotNull GuiGraphicsExtractor g, @NotNull View view, boolean showPurse) {
        final Font font = Minecraft.getInstance().font;
        final int h = height(showPurse);
        g.fill(0, 0, WIDTH, h, BACKGROUND);
        int y = PADDING;
        g.text(font, "§6§lSession", PADDING, y, 0xFFFFFFFF, true);
        final String time = "§7" + TimeUtil.formatHoursMinutes(view.sessionMs()) + " §8("
                + TimeUtil.formatHoursMinutes(view.activeMs()) + " active)";
        g.text(font, time, WIDTH - PADDING - font.width(time), y, 0xFFFFFFFF, true);
        y += LINE_HEIGHT;
        final String rate = Double.isFinite(view.perHour()) ? " §7" + signed(view.perHour()) + "/h" : " §8-/h";
        g.text(font, "§fProfit " + (view.profit() < 0 ? "§c" : "§a") + signed(view.profit()) + rate, PADDING, y,
                0xFFFFFFFF, true);
        y += LINE_HEIGHT;
        plot(g, view.points(), PADDING, y, WIDTH - 2 * PADDING, PROFIT_GRAPH_H, true,
                view.profit() < 0 ? LOSS_COLOUR : PROFIT_COLOUR);
        y += PROFIT_GRAPH_H;
        if (showPurse) {
            y += 3;
            g.text(font, "§fPurse §6" + (Double.isFinite(view.purse()) ? NumberUtil.formatCoins(view.purse())
                    : "§8no reading yet"), PADDING, y, 0xFFFFFFFF, true);
            y += LINE_HEIGHT;
            plot(g, view.points(), PADDING, y, WIDTH - 2 * PADDING, PURSE_GRAPH_H, false, PURSE_COLOUR);
        }
    }

    /**
     * One line over the session's time (x: session start to now). {@code profit}: the profit values, with 0 on the
     * axis and the area filled; else the purse values, fitted to their range, gaps where unknown.
     */
    private static void plot(GuiGraphicsExtractor g, List<SessionTimeline.Point> points, int x, int y, int w, int h,
                             boolean profit, int colour) {
        g.fill(x, y, x + w, y + h, PLOT_BACKGROUND);
        if (points.size() < 2) {
            return;
        }
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (SessionTimeline.Point point : points) {
            final double v = profit ? point.profit() : point.purse();
            if (Double.isFinite(v)) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
        }
        if (min > max) {
            return;
        }
        if (profit) {
            min = Math.min(0, min);
            max = Math.max(0, max);
        }
        if (max - min < 1e-9) {
            max += 1;
            min -= profit && min >= 0 ? 0 : 1;
        }
        final long t0 = points.getFirst().at();
        final long span = Math.max(1, points.getLast().at() - t0);
        final double lo = min;
        final double range = max - min;
        final int top = y + 1;
        final int plotH = h - 2;
        final int zero = top + plotH - (int) Math.round((0 - lo) / range * plotH);
        if (profit && min < 0) {
            g.fill(x, zero, x + w, zero + 1, GRID);
        }
        int px = Integer.MIN_VALUE;
        int py = 0;
        for (SessionTimeline.Point point : points) {
            final double v = profit ? point.profit() : point.purse();
            if (!Double.isFinite(v)) {
                px = Integer.MIN_VALUE; // unknown purse: a gap
                continue;
            }
            final int cx = x + (int) Math.round((point.at() - t0) / (double) span * (w - 1));
            final int cy = top + plotH - 1 - (int) Math.round((v - lo) / range * (plotH - 1));
            if (px != Integer.MIN_VALUE && cx > px) {
                final int base = profit ? Math.min(zero, top + plotH - 1) : Integer.MIN_VALUE;
                LinePlot.segment(g, px, py, cx, cy, colour, base);
            }
            px = cx;
            py = cy;
        }
    }

    private static String signed(double coins) {
        return (coins < 0 ? "-" : "+") + NumberUtil.formatCoins(Math.abs(coins));
    }
}
