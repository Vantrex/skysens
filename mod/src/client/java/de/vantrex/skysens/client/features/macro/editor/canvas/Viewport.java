package de.vantrex.skysens.client.features.macro.editor.canvas;

import de.vantrex.skysens.client.features.macro.model.ViewportState;

import java.util.List;

/**
 * Pan and zoom of a canvas. {@code panX/panY} are in screen units relative to the canvas' top left corner:
 * {@code screen = world * zoom + pan}. Zoom uses discrete steps, because glyphs at arbitrary fractional scales look soft.
 */
public final class Viewport {

    /** The steps below 50% are overviews, so that a fit can show a large workflow in a small window. */
    public static final double[] STEPS = {0.1, 0.15, 0.2, 0.25, 0.33, 0.4, 0.5, 0.67, 0.8, 1.0, 1.25, 1.5, 2.0};

    /** A node's rectangle in world units. */
    public record Box(double x, double y, double w, double h) {
    }

    public double panX;
    public double panY;
    public double zoom = 1.0;

    public void load(ViewportState state) {
        this.panX = state.x;
        this.panY = state.y;
        this.zoom = snap(state.zoom);
    }

    public void store(ViewportState state) {
        state.x = this.panX;
        state.y = this.panY;
        state.zoom = this.zoom;
    }

    /** Whether the saved state is the untouched default, i.e. the workflow was never panned or zoomed. */
    public static boolean isDefault(ViewportState state) {
        return state.x == 0 && state.y == 0 && state.zoom == 1.0;
    }

    /** Whole pixels, so grid, wires and nodes (drawn under a pose translation) agree on the same offset. */
    public int originX() {
        return (int) Math.round(this.panX);
    }

    public int originY() {
        return (int) Math.round(this.panY);
    }

    public double toScreenX(double worldX) {
        return worldX * this.zoom + this.originX();
    }

    public double toScreenY(double worldY) {
        return worldY * this.zoom + this.originY();
    }

    public double toWorldX(double screenX) {
        return (screenX - this.originX()) / this.zoom;
    }

    public double toWorldY(double screenY) {
        return (screenY - this.originY()) / this.zoom;
    }

    public void pan(double dx, double dy) {
        this.panX += dx;
        this.panY += dy;
    }

    /**
     * Screen radius in which a port or badge of the given world radius is hit: at least 8 units, but shrinking with
     * the nodes below 50% zoom, so that it does not cover a whole node there.
     */
    public double hitReach(double worldRadius) {
        final double reach = Math.max(8.0, worldRadius * this.zoom);
        return Math.min(reach, Math.max(3.0, 16.0 * this.zoom));
    }

    /** One zoom step in (+1) or out (-1), keeping the world point under the screen point (cx, cy) fixed. */
    public void zoomStep(double cx, double cy, int direction) {
        int index = 0;
        for (int i = 0; i < STEPS.length; i++) {
            if (Math.abs(STEPS[i] - this.zoom) < Math.abs(STEPS[index] - this.zoom)) {
                index = i;
            }
        }
        final int next = Math.max(0, Math.min(STEPS.length - 1, index + direction));
        this.zoomTo(cx, cy, STEPS[next]);
    }

    public void zoomTo(double cx, double cy, double newZoom) {
        final double worldX = this.toWorldX(cx);
        final double worldY = this.toWorldY(cy);
        this.zoom = newZoom;
        this.panX = cx - worldX * newZoom;
        this.panY = cy - worldY * newZoom;
    }

    /** Fits the world bounds into a view of the given size (both relative to the canvas), never zooming in past 100%. */
    public void fit(double minX, double minY, double maxX, double maxY, int viewW, int viewH, int padding) {
        final double boundsW = Math.max(1, maxX - minX);
        final double boundsH = Math.max(1, maxY - minY);
        final double wanted = Math.min((viewW - 2.0 * padding) / boundsW, (viewH - 2.0 * padding) / boundsH);
        double chosen = STEPS[0];
        for (double step : STEPS) {
            if (step <= wanted && step <= 1.0) {
                chosen = step;
            }
        }
        this.zoom = chosen;
        this.panX = viewW / 2.0 - (minX + maxX) / 2.0 * chosen;
        this.panY = viewH / 2.0 - (minY + maxY) / 2.0 * chosen;
    }

    /** Whether at least one of the boxes is in view, see {@link #shows}. */
    public boolean showsAny(List<Box> boxes, int viewW, int viewH, int margin) {
        return boxes.stream().anyMatch(box -> this.shows(box.x(), box.y(), box.w(), box.h(), viewW, viewH, margin));
    }

    /** Fits all boxes (there must be at least one), see {@link #fit(double, double, double, double, int, int, int)}. */
    public void fit(List<Box> boxes, int viewW, int viewH, int padding) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Box box : boxes) {
            minX = Math.min(minX, box.x());
            minY = Math.min(minY, box.y());
            maxX = Math.max(maxX, box.x() + box.w());
            maxY = Math.max(maxY, box.y() + box.h());
        }
        this.fit(minX, minY, maxX, maxY, viewW, viewH, padding);
    }

    /**
     * {@link #fit(List, int, int, int)} with a result that shows a box: boxes too far apart for the smallest zoom can
     * leave the middle of the fitted view empty, then it is centred on the first one.
     */
    public void fitToShow(List<Box> boxes, int viewW, int viewH, int padding, int margin) {
        this.fit(boxes, viewW, viewH, padding);
        if (!this.showsAny(boxes, viewW, viewH, margin)) {
            final Box first = boxes.getFirst();
            this.centerOn(first.x() + first.w() / 2, first.y() + first.h() / 2, viewW, viewH);
        }
    }

    /**
     * Whether a world rectangle counts as "in view" in a canvas of the given size: it lies completely inside, at
     * least {@code margin} away from every edge. Along an axis where it is too large for that at this zoom (a big
     * sticky note) it can never be completely visible, so it counts when it covers at least half of the canvas there.
     */
    public boolean shows(double worldX, double worldY, double w, double h, int viewW, int viewH, int margin) {
        return axisShows(this.toScreenX(worldX), w * this.zoom, viewW, margin)
                && axisShows(this.toScreenY(worldY), h * this.zoom, viewH, margin);
    }

    private static boolean axisShows(double start, double length, int view, int margin) {
        if (length <= view - 2.0 * margin) {
            return start >= margin && start + length <= view - margin;
        }
        return Math.min(start + length, view) - Math.max(start, 0) >= view / 2.0;
    }

    /** Pans so that the world point is in the middle of the canvas; the zoom stays. */
    public void centerOn(double worldX, double worldY, int viewW, int viewH) {
        this.panX = viewW / 2.0 - worldX * this.zoom;
        this.panY = viewH / 2.0 - worldY * this.zoom;
    }

    private static double snap(double value) {
        double best = STEPS[0];
        for (double step : STEPS) {
            if (Math.abs(step - value) < Math.abs(best - value)) {
                best = step;
            }
        }
        return best;
    }

}
