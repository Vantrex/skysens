package de.vantrex.skysens.client.features.visuals.fireveil.render;

import de.vantrex.skysens.client.features.visuals.config.FireVeilStyle;
import net.minecraft.util.Mth;

/** The drawn Fire Veil replacements. Everything stays below eye height, so it never covers the first-person view. */
final class VeilShapes {

    private static final float TAU = (float) (2 * Math.PI);
    /** Above the ground, against flickering with the floor. */
    private static final float GROUND = 0.04f;

    /** Glyphs as lines {x0, y0, x1, y1} in a box one wide and 1.4 high. */
    private static final float[][][] GLYPHS = {
            {{0.5f, 0, 0.5f, 1.4f}, {0.5f, 1.4f, 1, 0.9f}, {1, 0.9f, 0.5f, 0.55f}},
            {{0, 0, 0, 1.4f}, {0, 1.4f, 1, 0.7f}, {0, 0.7f, 1, 0}},
            {{0, 0, 0.5f, 1.4f}, {0.5f, 1.4f, 1, 0}, {0.25f, 0.55f, 0.75f, 0.55f}},
            {{0, 0.7f, 0.5f, 1.4f}, {0.5f, 1.4f, 1, 0.7f}, {1, 0.7f, 0.5f, 0}, {0.5f, 0, 0, 0.7f}},
            {{0.5f, 0, 0.5f, 1.4f}, {0, 0.45f, 1, 0.95f}},
            {{0, 0, 0, 1.4f}, {1, 0, 1, 1.4f}, {0, 0.95f, 1, 0.45f}},
            {{0.5f, 0, 0.5f, 1.4f}, {0.5f, 0.6f, 0, 1.2f}, {0.5f, 0.6f, 1, 1.2f}},
            {{0.9f, 1.4f, 0.1f, 0.8f}, {0.1f, 0.8f, 0.9f, 0.6f}, {0.9f, 0.6f, 0.1f, 0}},
    };

    private final VeilTint base;
    private final VeilTint hot;
    private final VeilTint accent;
    private final float[] heights = new float[VeilMesh.SEGMENTS + 1];

    VeilShapes(int rgb) {
        this.base = VeilTint.of(rgb);
        this.hot = this.base.lighter(0.65f);
        this.accent = this.base.turned(18f).lighter(0.15f);
    }

    /** {@code time} in seconds, {@code radius} of the ring in blocks. */
    void draw(FireVeilStyle style, VeilMesh mesh, double time, float radius) {
        switch (style) {
            case RING -> this.ring(mesh, time, radius);
            case WALL -> this.wall(mesh, time, radius);
            case RUNES -> this.runes(mesh, time, radius);
            case VORTEX -> this.vortex(mesh, time, radius);
            default -> {
            }
        }
    }

    /** A glowing ring on the ground with two comets running around it and waves of light spreading inside. */
    private void ring(VeilMesh mesh, double time, float radius) {
        final float turn = phase(time, 0.32);
        final float breath = 0.9f + 0.1f * Mth.sin(phase(time, 0.45));
        mesh.weights(angle -> 1f);
        mesh.paint(this.base, 0.2f);
        mesh.band(radius * 0.45f, GROUND, 0, radius, GROUND, 0.34f * breath);
        mesh.band(radius, GROUND, 0.34f * breath, radius + 0.55f, GROUND, 0);
        for (int wave = 0; wave < 2; wave++) {
            final float progress = fraction(time * 0.55 + wave * 0.5);
            mesh.circle(radius * progress, GROUND + 0.005f, 0.28f, 0.35f * Mth.sin(progress * Mth.PI) * progress);
        }
        mesh.weights(angle -> 0.6f + 0.4f * comet(angle, turn, 2, 3f));
        mesh.paint(this.base, 0.32f);
        mesh.band(radius, GROUND, 0.75f, radius, 0.42f, 0);
        mesh.circle(radius, GROUND + 0.01f, 0.2f, 0.95f);
        mesh.weights(angle -> 0.35f + 0.65f * comet(angle, turn, 2, 5f));
        mesh.paint(this.hot, 0.27f);
        mesh.circle(radius, GROUND + 0.02f, 0.08f, 1f);
        mesh.band(radius, GROUND, 0.7f, radius, 0.2f, 0);
    }

    /** A low translucent wall like a curtain of light, with a waving upper edge. */
    private void wall(VeilMesh mesh, double time, float radius) {
        final float slow = phase(time, 0.11);
        final float fast = phase(time, 0.29);
        for (int i = 0; i <= VeilMesh.SEGMENTS; i++) {
            final float angle = TAU * i / VeilMesh.SEGMENTS;
            this.heights[i] = 0.95f + 0.16f * Mth.sin(3 * angle + fast) + 0.09f * Mth.sin(7 * angle - 2 * slow);
        }
        mesh.weights(angle -> 1f);
        mesh.paint(this.base, 0.23f);
        mesh.band(radius - 0.7f, GROUND, 0, radius, GROUND, 0.4f);
        mesh.band(radius, GROUND, 0.4f, radius + 0.5f, GROUND, 0);
        mesh.weights(angle -> 0.8f + 0.2f * Mth.sin(5 * angle - fast));
        mesh.paint(this.base, 0.16f);
        mesh.curtain(radius, 0.03f, 0.3f, 0.68f, 0.48f, this.heights);
        mesh.curtain(radius, 0.3f, 0.7f, 0.48f, 0.3f, this.heights);
        mesh.curtain(radius, 0.7f, 1f, 0.3f, 0.2f, this.heights);
        // folds of light drifting through the curtain
        mesh.weights(angle -> pow4(0.5f + 0.5f * Mth.sin(9 * angle + fast + 1.5f * Mth.sin(2 * angle - slow))));
        mesh.paint(this.accent, 0.36f);
        mesh.curtain(radius - 0.02f, 0.03f, 0.5f, 0.55f, 0.35f, this.heights);
        mesh.curtain(radius - 0.02f, 0.5f, 1.15f, 0.35f, 0, this.heights);
        mesh.weights(angle -> 0.75f + 0.25f * Mth.sin(3 * angle + fast));
        mesh.paint(this.base.lighter(0.3f), 0.34f);
        mesh.curtain(radius, 0.91f, 1f, 0, 0.7f, this.heights);
        mesh.curtain(radius, 1f, 1.06f, 0.7f, 0, this.heights);
        mesh.paint(this.hot, 0.27f);
        mesh.circle(radius, GROUND + 0.01f, 0.09f, 0.95f);
    }

    /** A magic circle: glyphs between two rings, a turning star inside and glyphs floating above the edge. */
    private void runes(VeilMesh mesh, double time, float radius) {
        final float inner = radius - 0.72f;
        mesh.weights(angle -> 1f);
        mesh.paint(this.base, 0.18f);
        mesh.band(inner, GROUND, 0.16f, radius, GROUND, 0.26f);
        mesh.band(radius * 0.5f, GROUND, 0, inner, GROUND, 0.16f);
        mesh.band(radius, GROUND, 0.26f, radius + 0.4f, GROUND, 0);
        mesh.paint(this.base, 0.27f);
        mesh.circle(radius, GROUND + 0.01f, 0.1f, 0.95f);
        mesh.circle(inner, GROUND + 0.01f, 0.08f, 0.85f);

        final float starTurn = -phase(time, 0.035);
        mesh.paint(this.accent, 0.36f);
        for (int corner = 0; corner < 6; corner++) {
            final float from = starTurn + TAU * corner / 6;
            final float to = from + TAU / 3;
            mesh.groundLine(inner * Mth.cos(from), inner * Mth.sin(from), inner * Mth.cos(to), inner * Mth.sin(to),
                    GROUND + 0.015f, 0.07f, 0.8f);
        }

        final int lying = 20;
        final float lyingTurn = phase(time, 0.03);
        for (int i = 0; i < lying; i++) {
            final float shimmer = 0.6f + 0.4f * Mth.sin(phase(time, 0.4) + i * 2.4f);
            final VeilMesh.GlyphAnchor anchor =
                    new VeilMesh.GlyphAnchor(lyingTurn + TAU * i / lying, inner + 0.15f, GROUND + 0.02f, false);
            mesh.paint(this.base, 0.2f);
            this.glyph(mesh, i, anchor, 0.3f, 0.1f, 0.45f * shimmer);
            mesh.paint(this.hot, 0.2f);
            this.glyph(mesh, i, anchor, 0.3f, 0.045f, shimmer);
        }
        final int floating = 12;
        final float floatingTurn = -phase(time, 0.045);
        for (int i = 0; i < floating; i++) {
            final float bob = Mth.sin(phase(time, 0.3) + i * 1.7f);
            final VeilMesh.GlyphAnchor anchor = new VeilMesh.GlyphAnchor(
                    floatingTurn + TAU * i / floating, radius, 0.4f + 0.07f * bob, true);
            mesh.paint(this.base, 0.32f);
            this.glyph(mesh, i + 3, anchor, 0.34f, 0.1f, 0.5f);
            mesh.paint(this.hot, 0.23f);
            this.glyph(mesh, i + 3, anchor, 0.34f, 0.045f, 0.85f + 0.15f * bob);
        }
    }

    private void glyph(VeilMesh mesh, int index, VeilMesh.GlyphAnchor anchor, float size, float halfWidth, float alpha) {
        for (final float[] line : GLYPHS[index % GLYPHS.length]) {
            mesh.stroke(anchor, (line[0] - 0.5f) * size, line[1] * size, (line[2] - 0.5f) * size, line[3] * size,
                    halfWidth, alpha);
        }
    }

    /** Ribbons of light winding upwards around the caster, with sparks rising between them. */
    private void vortex(VeilMesh mesh, double time, float radius) {
        final float turn = phase(time, 0.28);
        mesh.weights(angle -> 0.7f + 0.3f * comet(angle, turn, 5, 2f));
        mesh.paint(this.base, 0.23f);
        mesh.band(radius - 1.1f, GROUND, 0, radius, GROUND, 0.42f);
        mesh.band(radius, GROUND, 0.42f, radius + 0.5f, GROUND, 0);
        mesh.paint(this.hot, 0.27f);
        mesh.circle(radius, GROUND + 0.01f, 0.07f, 0.7f);
        for (int ribbon = 0; ribbon < 5; ribbon++) {
            final float start = turn + TAU * ribbon / 5;
            mesh.paint(ribbon % 2 == 0 ? this.base : this.accent, 0.2f);
            ribbon(mesh, start, radius, 0.2f, 0.8f);
            mesh.paint(this.hot, 0.27f);
            ribbon(mesh, start, radius, 0.05f, 0.95f);
        }
        mesh.paint(this.hot, 0.36f);
        for (int i = 0; i < 26; i++) {
            final float seed = fraction(i * 0.618034);
            final float life = fraction(time * (0.35 + 0.25 * seed) + seed * 7);
            final float angle = turn * (i % 2 == 0 ? 1 : 0) + TAU * seed + life * 1.4f;
            mesh.spark(angle, radius - 0.5f * fraction(seed * 13), 0.1f + 1.25f * life, 0.055f,
                    0.95f * Mth.sin(life * Mth.PI));
        }
    }

    private static void ribbon(VeilMesh mesh, float start, float radius, float halfHeight, float alpha) {
        final int steps = 36;
        float lastX = 0;
        float lastY = 0;
        float lastZ = 0;
        float lastHalf = 0;
        float lastAlpha = 0;
        for (int step = 0; step <= steps; step++) {
            final float s = (float) step / steps;
            final float swell = Mth.sin(s * Mth.PI);
            final float angle = start - s * TAU * 0.42f;
            final float r = radius - 0.35f * s;
            final float x = r * Mth.cos(angle);
            final float y = 0.08f + 1.15f * s;
            final float z = r * Mth.sin(angle);
            final float half = halfHeight * (0.35f + 0.65f * swell);
            final float a = alpha * (float) Math.sqrt(Math.max(swell, 0f));
            if (step > 0) {
                for (int side = -1; side <= 1; side += 2) {
                    mesh.vertex(lastX, lastY, lastZ, lastAlpha);
                    mesh.vertex(x, y, z, a);
                    mesh.vertex(x, y + side * half, z, 0);
                    mesh.vertex(lastX, lastY + side * lastHalf, lastZ, 0);
                }
            }
            lastX = x;
            lastY = y;
            lastZ = z;
            lastHalf = half;
            lastAlpha = a;
        }
    }

    /** 1 at the head of each of {@code count} comets, falling off behind it. */
    private static float comet(float angle, float turn, int count, float sharpness) {
        final float behind = fraction((turn - angle) * count / TAU);
        // the short rise keeps the head from being a hard edge
        final float rise = Math.min(1f, behind * 14f);
        return rise * (float) Math.pow(1f - behind, sharpness);
    }

    /** An angle from 0 to 2 pi that makes {@code turnsPerSecond}. */
    private static float phase(double time, double turnsPerSecond) {
        return fraction(time * turnsPerSecond) * TAU;
    }

    private static float fraction(double value) {
        return (float) (value - Math.floor(value));
    }

    private static float pow4(float value) {
        return value * value * value * value;
    }

}
