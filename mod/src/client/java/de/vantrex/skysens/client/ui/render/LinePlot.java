package de.vantrex.skysens.client.ui.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Line drawing for charts: the GUI only fills rectangles, so a line is drawn one pixel column at a time. */
public final class LinePlot {

    private LinePlot() {
    }

    /**
     * A 1 px line from one point to the next. {@code base}: the y of the axis to fill the area between line and axis
     * to, faintly in the line's colour; {@link Integer#MIN_VALUE} for no area.
     */
    public static void segment(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour, int base) {
        final int dx = Math.max(1, x1 - x0);
        final int areaColour = RenderUtil.withAlpha(colour, 0.16f);
        for (int c = 0; c < dx; c++) {
            final float ya = y0 + (y1 - y0) * (c / (float) dx);
            final float yb = y0 + (y1 - y0) * ((c + 1) / (float) dx);
            final int top = Math.round(Math.min(ya, yb));
            final int bottom = Math.max(top + 1, Math.round(Math.max(ya, yb)) + 1);
            if (base != Integer.MIN_VALUE) {
                if (bottom < base) {
                    g.fill(x0 + c, bottom, x0 + c + 1, base, areaColour);
                } else if (top > base + 1) {
                    g.fill(x0 + c, base + 1, x0 + c + 1, top, areaColour);
                }
            }
            g.fill(x0 + c, top, x0 + c + 1, bottom, colour);
        }
    }
}
