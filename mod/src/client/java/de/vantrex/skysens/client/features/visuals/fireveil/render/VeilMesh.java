package de.vantrex.skysens.client.features.visuals.fireveil.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Writes soft-edged shapes around one veil's centre into a buffer. All softness comes from alpha gradients between
 * vertices. Colours are premultiplied: {@code glow} 0 covers what is behind like glass, 1 only adds light.
 */
final class VeilMesh {

    /** Segments of a full circle. */
    static final int SEGMENTS = 96;
    private static final float[] COS = new float[SEGMENTS + 1];
    private static final float[] SIN = new float[SEGMENTS + 1];
    /** Shapes fade out between these distances to the camera, so nothing fills the screen from close up. */
    private static final float NEAR_START = 0.4f;
    private static final float NEAR_END = 1.6f;

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            final double angle = 2 * Math.PI * (i % SEGMENTS) / SEGMENTS;
            COS[i] = (float) Math.cos(angle);
            SIN[i] = (float) Math.sin(angle);
        }
    }

    private final VertexConsumer buffer;
    private final PoseStack.Pose pose;
    private final float originX;
    private final float originY;
    private final float originZ;
    private final float strength;
    private final float[] weights = new float[SEGMENTS + 1];
    private VeilTint tint = new VeilTint(1, 1, 1);
    private float glow;

    /** The origin is the veil's centre on the ground, relative to the camera. */
    VeilMesh(VertexConsumer buffer, PoseStack.Pose pose, float originX, float originY, float originZ, float strength) {
        this.buffer = buffer;
        this.pose = pose;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.strength = strength;
    }

    VeilMesh paint(VeilTint tint, float glow) {
        this.tint = tint;
        this.glow = glow;
        return this;
    }

    void vertex(float x, float y, float z, float alpha) {
        final float px = this.originX + x;
        final float py = this.originY + y;
        final float pz = this.originZ + z;
        final float distance = (float) Math.sqrt(px * px + py * py + pz * pz);
        final float near = Math.clamp((distance - NEAR_START) / (NEAR_END - NEAR_START), 0f, 1f);
        final float a = Math.clamp(alpha * this.strength, 0f, 1f) * near;
        this.buffer.addVertex(this.pose, px, py, pz).setColor(
                (int) (this.tint.r() * a * 255f + 0.5f),
                (int) (this.tint.g() * a * 255f + 0.5f),
                (int) (this.tint.b() * a * 255f + 0.5f),
                (int) (a * (1f - this.glow) * 255f + 0.5f));
    }

    /** Sets how strong {@link #band} is in each direction. */
    void weights(AngleWeight weight) {
        for (int i = 0; i < SEGMENTS; i++) {
            this.weights[i] = weight.at((float) (2 * Math.PI * i / SEGMENTS));
        }
        this.weights[SEGMENTS] = this.weights[0];
    }

    /** A closed strip between two circles, each with its own radius, height and alpha, times the {@link #weights}. */
    void band(float r0, float y0, float a0, float r1, float y1, float a1) {
        for (int i = 0; i < SEGMENTS; i++) {
            final int j = i + 1;
            this.vertex(r0 * COS[i], y0, r0 * SIN[i], a0 * this.weights[i]);
            this.vertex(r0 * COS[j], y0, r0 * SIN[j], a0 * this.weights[j]);
            this.vertex(r1 * COS[j], y1, r1 * SIN[j], a1 * this.weights[j]);
            this.vertex(r1 * COS[i], y1, r1 * SIN[i], a1 * this.weights[i]);
        }
    }

    /** A flat circle line that fades to both sides. */
    void circle(float radius, float y, float halfWidth, float alpha) {
        this.band(radius - halfWidth, y, 0, radius, y, alpha);
        this.band(radius, y, alpha, radius + halfWidth, y, 0);
    }

    /** A strip standing on a circle whose upper edge has a height per direction. */
    void curtain(float radius, float from, float to, float alphaFrom, float alphaTo, float[] heights) {
        for (int i = 0; i < SEGMENTS; i++) {
            final int j = i + 1;
            final float xi = radius * COS[i];
            final float zi = radius * SIN[i];
            final float xj = radius * COS[j];
            final float zj = radius * SIN[j];
            this.vertex(xi, from * heights[i], zi, alphaFrom * this.weights[i]);
            this.vertex(xj, from * heights[j], zj, alphaFrom * this.weights[j]);
            this.vertex(xj, to * heights[j], zj, alphaTo * this.weights[j]);
            this.vertex(xi, to * heights[i], zi, alphaTo * this.weights[i]);
        }
    }

    /** A straight line on the ground that fades to both sides. */
    void groundLine(float x0, float z0, float x1, float z1, float y, float halfWidth, float alpha) {
        final float length = (float) Math.hypot(x1 - x0, z1 - z0);
        final float nx = -(z1 - z0) / length * halfWidth;
        final float nz = (x1 - x0) / length * halfWidth;
        for (int side = -1; side <= 1; side += 2) {
            this.vertex(x0, y, z0, alpha);
            this.vertex(x1, y, z1, alpha);
            this.vertex(x1 + side * nx, y, z1 + side * nz, 0);
            this.vertex(x0 + side * nx, y, z0 + side * nz, 0);
        }
    }

    /**
     * A line of a glyph, fading to both sides. {@code u} runs along the circle and {@code v} up (standing glyphs) or
     * outwards (glyphs lying on the ground), both in blocks from the glyph's anchor.
     */
    void stroke(GlyphAnchor anchor, float u0, float v0, float u1, float v1, float halfWidth, float alpha) {
        final float length = (float) Math.hypot(u1 - u0, v1 - v0);
        final float nu = -(v1 - v0) / length * halfWidth;
        final float nv = (u1 - u0) / length * halfWidth;
        for (int side = -1; side <= 1; side += 2) {
            this.glyphVertex(anchor, u0, v0, alpha);
            this.glyphVertex(anchor, u1, v1, alpha);
            this.glyphVertex(anchor, u1 + side * nu, v1 + side * nv, 0);
            this.glyphVertex(anchor, u0 + side * nu, v0 + side * nv, 0);
        }
    }

    private void glyphVertex(GlyphAnchor anchor, float u, float v, float alpha) {
        final float angle = anchor.angle + u / anchor.radius;
        final float radius = anchor.standing ? anchor.radius : anchor.radius + v;
        final float y = anchor.standing ? anchor.y + v : anchor.y;
        this.vertex(radius * (float) Math.cos(angle), y, radius * (float) Math.sin(angle), alpha);
    }

    /** A small upright diamond facing the centre, bright in the middle. */
    void spark(float angle, float radius, float y, float size, float alpha) {
        final float cos = (float) Math.cos(angle);
        final float sin = (float) Math.sin(angle);
        final float x = radius * cos;
        final float z = radius * sin;
        final float tx = -sin * size;
        final float tz = cos * size;
        for (int side = -1; side <= 1; side += 2) {
            this.vertex(x, y, z, alpha);
            this.vertex(x, y + size * 1.6f, z, 0);
            this.vertex(x + side * tx, y, z + side * tz, 0);
            this.vertex(x, y - size * 1.6f, z, 0);
        }
    }

    interface AngleWeight {

        float at(float angle);

    }

    record GlyphAnchor(float angle, float radius, float y, boolean standing) {
    }

}
