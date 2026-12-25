package de.vantrex.skysens.client.ui;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Geometry of the {@link HudEditorScreen}: snapping and where the help box goes. No Minecraft, so it can be tested. */
final class HudEditorLayout {

    private static final float EPSILON = 0.001f;

    record Rect(float left, float top, float width, float height) {

        /** Area shared with the other rectangle, 0 if they don't touch. */
        float overlap(Rect other) {
            final float x = Math.min(this.left + this.width, other.left + other.width) - Math.max(this.left, other.left);
            final float y = Math.min(this.top + this.height, other.top + other.height) - Math.max(this.top, other.top);
            return x > 0f && y > 0f ? x * y : 0f;
        }
    }

    /**
     * Where a dragged element goes.
     *
     * @param guideX x of the vertical line it snapped to, null if it didn't snap horizontally
     * @param guideY y of the horizontal line it snapped to, null if it didn't snap vertically
     */
    record Snap(float left, float top, @Nullable Float guideX, @Nullable Float guideY) {
    }

    private record Span(float start, float size) {
    }

    private record Axis(float position, @Nullable Float guide) {
    }

    private HudEditorLayout() {
    }

    /**
     * Snaps the element, per axis, to the nearest of: the screen edges, the screen centre (its centre), the edges of
     * other elements (aligned or side by side) and their centres, if that is at most {@code threshold} away. It is kept
     * on the screen first, and never snapped to a position outside it.
     */
    static Snap snap(Rect moving, List<Rect> others, int screenWidth, int screenHeight, float threshold) {
        final Axis x = snapAxis(moving.left, moving.width, screenWidth,
                others.stream().map(r -> new Span(r.left, r.width)).toList(), threshold);
        final Axis y = snapAxis(moving.top, moving.height, screenHeight,
                others.stream().map(r -> new Span(r.top, r.height)).toList(), threshold);
        return new Snap(x.position, y.position, x.guide, y.guide);
    }

    private static Axis snapAxis(float position, float size, float screen, List<Span> others, float threshold) {
        final float max = Math.max(0f, screen - size);
        final float clamped = Math.clamp(position, 0f, max);
        // {line, offset of the element's point that goes onto it}
        final List<float[]> candidates = new ArrayList<>();
        candidates.add(new float[]{0f, 0f});
        candidates.add(new float[]{screen, size});
        candidates.add(new float[]{screen / 2f, size / 2f});
        for (final Span other : others) {
            for (final float line : new float[]{other.start, other.start + other.size}) {
                candidates.add(new float[]{line, 0f});
                candidates.add(new float[]{line, size});
            }
            candidates.add(new float[]{other.start + other.size / 2f, size / 2f});
        }
        float best = clamped;
        Float guide = null;
        float bestDistance = threshold + EPSILON;
        for (final float[] candidate : candidates) {
            final float snapped = candidate[0] - candidate[1];
            final float distance = Math.abs(snapped - clamped);
            if (distance < bestDistance && snapped >= -EPSILON && snapped <= max + EPSILON) {
                best = Math.clamp(snapped, 0f, max);
                guide = candidate[0];
                bestDistance = distance;
            }
        }
        return new Axis(best, guide);
    }

    /**
     * A place for the help box that covers none of the {@code occupied} rectangles: at the top or bottom if possible,
     * else anywhere. If there is no free place, the one that covers least.
     */
    static Rect placeHint(int screenWidth, int screenHeight, float width, float height, List<Rect> occupied,
                          float margin) {
        final float centre = (screenWidth - width) / 2f;
        final float right = screenWidth - width - margin;
        final float bottom = screenHeight - height - margin;
        final List<Rect> candidates = new ArrayList<>();
        for (final float x : new float[]{centre, margin, right}) {
            candidates.add(new Rect(x, margin, width, height));
            candidates.add(new Rect(x, bottom, width, height));
        }
        candidates.add(new Rect(centre, (screenHeight - height) / 2f, width, height));
        for (float y = margin; y <= bottom; y += margin) {
            for (final float x : new float[]{centre, margin, right}) {
                candidates.add(new Rect(x, y, width, height));
            }
        }
        Rect best = candidates.getFirst();
        float bestCovered = Float.MAX_VALUE;
        for (final Rect candidate : candidates) {
            float covered = 0f;
            for (final Rect rect : occupied) {
                covered += candidate.overlap(rect);
            }
            if (covered < bestCovered) {
                best = candidate;
                bestCovered = covered;
                if (covered == 0f) {
                    break;
                }
            }
        }
        return best;
    }

}
