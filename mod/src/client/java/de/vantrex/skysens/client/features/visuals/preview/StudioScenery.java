package de.vantrex.skysens.client.features.visuals.preview;

import com.mojang.blaze3d.platform.NativeImage;
import de.vantrex.skysens.client.ui.render.UiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * The "studio" backdrop of the scale preview (T068): a dark rounded card with a soft vignette, a light that drifts
 * slowly across it, faint dust particles rising through the light and soft glows (floor disc, shadow).
 * <p>
 * All plain 2D GUI drawing from two small generated textures, so it needs no world:
 * <ul>
 *   <li>{@link #GLOW}: a 64x64 white radial falloff, tinted and stretched for every soft round shape;</li>
 *   <li>{@link #DISC}: a 64x64 lit disc (faint fill, bright rim, soft edge) for the floor disc;</li>
 *   <li>{@link #BACKDROP}: the static card (gradient, vignette, anti-aliased rounded corners), baked at the box's
 *       pixel size and rebuilt only when that size or the colours change.</li>
 * </ul>
 * Motion is a pure function of the clock (no per-tick state), so it is frame-rate independent and costs nothing
 * while the preview is not drawn. Coordinates are the config screen's virtual units unless noted.
 */
final class StudioScenery {

    private static final Identifier GLOW = Identifier.fromNamespaceAndPath("skysens", "preview/studio_glow");
    private static final Identifier DISC = Identifier.fromNamespaceAndPath("skysens", "preview/studio_disc");
    private static final Identifier BACKDROP = Identifier.fromNamespaceAndPath("skysens", "preview/studio_backdrop");
    private static final int GLOW_SIZE = 64;
    /** The backdrop is baked at most this big (GUI pixels per side); larger boxes stretch it, it is smooth anyway. */
    private static final int MAX_BACKDROP_SIZE = 512;

    private static final int STUDIO_TOP = 0xFF20222C;
    private static final int STUDIO_BOTTOM = 0xFF0B0C11;
    /** Strength of the darkening towards the card's edges. */
    private static final float VIGNETTE = 0.55f;

    private static final int PARTICLES = 14;

    private static boolean glowReady;
    private static boolean discReady;
    private static int backdropW;
    private static int backdropH;
    private static int backdropRadius;
    private static int backdropAccent;

    private StudioScenery() {
    }

    /**
     * The static card filling the box.
     *
     * @param pixelW  the box width in GUI pixels (the bake resolution)
     * @param pixelH  the box height in GUI pixels
     * @param radius  corner radius in GUI pixels
     * @param accent  accent colour, used for a faint tint near the floor
     */
    static void backdrop(GuiGraphicsExtractor g, int x, int y, int width, int height, int pixelW, int pixelH,
                         int radius, int accent) {
        int bw = Mth.clamp(pixelW, 4, MAX_BACKDROP_SIZE);
        int bh = Mth.clamp(pixelH, 4, MAX_BACKDROP_SIZE);
        if (bw != backdropW || bh != backdropH || radius != backdropRadius || accent != backdropAccent) {
            bakeBackdrop(bw, bh, radius, accent);
        }
        g.blit(RenderPipelines.GUI_TEXTURED, BACKDROP, x, y, 0f, 0f, width, height, bw, bh, bw, bh);
    }

    /**
     * A soft round glow centred on {@code cx, cy} (float, so slow motion stays smooth), {@code w} by {@code h} across
     * where it fades out completely.
     */
    static void glow(GuiGraphicsExtractor g, float cx, float cy, float w, float h, int argb) {
        if (w < 0.5f || h < 0.5f || ARGB.alpha(argb) == 0) {
            return;
        }
        ensureGlow();
        g.pose().pushMatrix();
        g.pose().translate(cx - w / 2f, cy - h / 2f);
        g.pose().scale(w / GLOW_SIZE, h / GLOW_SIZE);
        g.blit(RenderPipelines.GUI_TEXTURED, GLOW, 0, 0, 0f, 0f, GLOW_SIZE, GLOW_SIZE, GLOW_SIZE, GLOW_SIZE, argb);
        g.pose().popMatrix();
    }

    /**
     * The floor: a lit disc centred on {@code cx, cy}, {@code w} by {@code h} across (an ellipse, the floor seen from
     * slightly above), with a grid of one-block cells fading out towards its edge. The cells are drawn at the model's
     * size per block, so they are the size reference: a big player stands on small cells, a tiny one on huge cells.
     *
     * @param block one block in virtual units
     * @param glow  0..1 extra brightness (pulse after a scale change)
     */
    static void floor(GuiGraphicsExtractor g, float cx, float cy, float w, float h, float block, float glow,
                      int accent) {
        ensureDisc();
        float grow = 1f + 0.08f * glow;
        float dw = w * grow;
        float dh = h * grow;
        glow(g, cx, cy, dw * 1.5f, dh * 1.9f, ARGB.color(Math.round(40 + 110 * glow), accent));
        g.pose().pushMatrix();
        g.pose().translate(cx - dw / 2f, cy - dh / 2f);
        g.pose().scale(dw / GLOW_SIZE, dh / GLOW_SIZE);
        g.blit(RenderPipelines.GUI_TEXTURED, DISC, 0, 0, 0f, 0f, GLOW_SIZE, GLOW_SIZE, GLOW_SIZE, GLOW_SIZE,
                ARGB.color(Math.round(150 + 105 * glow), accent));
        g.pose().popMatrix();
        grid(g, cx, cy, w / 2f, h / 2f, block, ARGB.color(Math.round(125 + 80 * glow), accent));
    }

    /** One-block grid inside the ellipse with half-axes a, b; the player stands in the middle of a cell. */
    private static void grid(GuiGraphicsExtractor g, float cx, float cy, float a, float b, float block, int argb) {
        if (block <= 0f || a < 2f || b < 1f) {
            return;
        }
        float cell = block;
        while (cell < 5f) {
            cell *= 2f; // too fine to read: every 2nd, 4th... line
        }
        float depthCell = cell * (b / a); // the floor is squashed like the disc
        int alpha = ARGB.alpha(argb);
        int rgb = argb & 0xFFFFFF;
        for (float dx = cell / 2f; dx < a; dx += cell) {
            float chord = b * (float) Math.sqrt(1f - (dx / a) * (dx / a));
            int c = ARGB.color(Math.round(alpha * (1f - dx / a)), rgb);
            line(g, cx - dx, cy - chord, 1f, 2f * chord, c);
            line(g, cx + dx, cy - chord, 1f, 2f * chord, c);
        }
        for (float dy = depthCell / 2f; dy < b; dy += depthCell) {
            float chord = a * (float) Math.sqrt(1f - (dy / b) * (dy / b));
            int c = ARGB.color(Math.round(alpha * (1f - dy / b)), rgb);
            line(g, cx - chord, cy - dy, 2f * chord, 1f, c);
            line(g, cx - chord, cy + dy, 2f * chord, 1f, c);
        }
    }

    /** A thin filled rectangle at float coordinates. Width/height 1 is one GUI pixel's worth of line. */
    private static void line(GuiGraphicsExtractor g, float x, float y, float w, float h, int argb) {
        if (ARGB.alpha(argb) == 0) {
            return;
        }
        float px = 1f / UiScale.factor();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(w == 1f ? px : w, h == 1f ? px : h);
        g.fill(0, 0, 1, 1, argb);
        g.pose().popMatrix();
    }

    /** The drifting studio light: a large soft accent-tinted glow wandering slowly over the upper half. */
    static void driftingLight(GuiGraphicsExtractor g, int x, int y, int width, int height, float seconds, int accent) {
        float cx = x + width * (0.5f + 0.32f * Mth.sin(seconds * 0.21f));
        float cy = y + height * (0.30f + 0.10f * Mth.sin(seconds * 0.13f + 1.3f));
        float size = Math.max(width, height) * 1.25f;
        glow(g, cx, cy, size, size * 0.85f, ARGB.color(44, accent));
        glow(g, cx, cy, size * 0.45f, size * 0.4f, ARGB.color(26, 0xFFFFFF));
    }

    /**
     * Faint dust rising through the light: each particle's position is a function of time and its index, it fades in
     * at the bottom and out at the top. Kept away from the card's rounded corners.
     */
    static void particles(GuiGraphicsExtractor g, int x, int y, int width, int height, float seconds, int accent) {
        float inset = 6f;
        float span = height - 2 * inset;
        for (int i = 0; i < PARTICLES; i++) {
            float r1 = hash(i * 3 + 1);
            float r2 = hash(i * 3 + 2);
            float r3 = hash(i * 3 + 3);
            float speed = 0.035f + 0.05f * r2; // box heights per second
            float progress = (r3 + seconds * speed) % 1f;
            float px = x + inset + (width - 2 * inset) * ((r1 + 0.03f * Mth.sin(seconds * (0.6f + r2) + i)) % 1f);
            float py = y + inset + span * (1f - progress);
            float fade = Mth.sin(progress * Mth.PI);
            float twinkle = 0.75f + 0.25f * Mth.sin(seconds * (1.5f + 2f * r3) + i * 1.7f);
            int alpha = Math.round(110 * fade * twinkle);
            int colour = (i % 3 == 0) ? accent : 0xFFFFFF;
            float size = 0.8f + r2 * 0.9f;
            glow(g, px, py, size * 3.2f, size * 3.2f, ARGB.color(Math.max(0, alpha / 2), colour));
            g.pose().pushMatrix();
            g.pose().translate(px - size / 2f, py - size / 2f);
            g.pose().scale(size, size);
            g.fill(0, 0, 1, 1, ARGB.color(alpha, colour));
            g.pose().popMatrix();
        }
    }

    /** Stable pseudo-random 0..1 for an index (no Random object, the same every frame). */
    private static float hash(int n) {
        int h = n * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA77;
        h ^= h >>> 13;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static void ensureGlow() {
        if (glowReady) {
            return;
        }
        NativeImage image = new NativeImage(GLOW_SIZE, GLOW_SIZE, false);
        float c = (GLOW_SIZE - 1) / 2f;
        for (int py = 0; py < GLOW_SIZE; py++) {
            for (int px = 0; px < GLOW_SIZE; px++) {
                float d = Math.min(1f, (float) Math.hypot(px - c, py - c) / c);
                float a = 1f - d;
                a = a * a * (3f - 2f * a); // smoothstep: soft centre, no hard rim
                image.setPixel(px, py, ARGB.color(Math.round(a * 255f), 0xFFFFFF));
            }
        }
        register(GLOW, image, "skysens studio glow");
        glowReady = true;
    }

    private static void ensureDisc() {
        if (discReady) {
            return;
        }
        NativeImage image = new NativeImage(GLOW_SIZE, GLOW_SIZE, false);
        float c = (GLOW_SIZE - 1) / 2f;
        for (int py = 0; py < GLOW_SIZE; py++) {
            for (int px = 0; px < GLOW_SIZE; px++) {
                float d = (float) Math.hypot(px - c, py - c) / c;
                float fill = 0.30f * (1f - 0.4f * d);
                float rim = (float) Math.exp(-Math.pow((d - 0.86f) / 0.06f, 2));
                float edge = Mth.clamp((1f - d) / 0.08f, 0f, 1f);
                float a = Mth.clamp(Math.max(fill, rim), 0f, 1f) * edge;
                image.setPixel(px, py, ARGB.color(Math.round(a * 255f), 0xFFFFFF));
            }
        }
        register(DISC, image, "skysens studio disc");
        discReady = true;
    }

    private static void bakeBackdrop(int w, int h, int radius, int accent) {
        NativeImage image = new NativeImage(w, h, false);
        float r = Math.max(1, Math.min(radius, Math.min(w, h) / 2));
        for (int py = 0; py < h; py++) {
            float ty = py / (float) (h - 1);
            int base = ARGB.srgbLerp(ty, STUDIO_TOP, STUDIO_BOTTOM);
            // faint accent warmth near the floor
            float floor = Math.max(0f, 1f - Math.abs(ty - 0.86f) / 0.2f);
            base = ARGB.srgbLerp(floor * 0.10f, base, accent | 0xFF000000);
            for (int px = 0; px < w; px++) {
                float tx = px / (float) (w - 1);
                // vignette: darker towards the edges, strongest in the corners
                float ex = Math.abs(tx - 0.5f) * 2f;
                float ey = Math.abs(ty - 0.5f) * 2f;
                float v = Mth.clamp((float) Math.pow(Math.max(ex, 0f), 3) * 0.6f + (float) Math.pow(ey, 3) * 0.6f, 0f, 1f);
                int colour = ARGB.srgbLerp(v * VIGNETTE, base, 0xFF000000);
                image.setPixel(px, py, ARGB.color(Math.round(255f * cornerCoverage(px, py, w, h, r)), colour));
            }
        }
        register(BACKDROP, image, "skysens studio backdrop");
        backdropW = w;
        backdropH = h;
        backdropRadius = radius;
        backdropAccent = accent;
    }

    /** Anti-aliased coverage of pixel {@code px, py} by a rounded rectangle {@code w x h} with corner radius r. */
    private static float cornerCoverage(int px, int py, int w, int h, float r) {
        float cx = px + 0.5f;
        float cy = py + 0.5f;
        float dx = Math.max(0f, Math.max(r - cx, cx - (w - r)));
        float dy = Math.max(0f, Math.max(r - cy, cy - (h - r)));
        if (dx == 0f || dy == 0f) {
            return 1f;
        }
        float d = (float) Math.hypot(dx, dy);
        return Mth.clamp(r - d + 0.5f, 0f, 1f);
    }

    private static void register(Identifier id, NativeImage image, String label) {
        DynamicTexture texture = new DynamicTexture(() -> label, image);
        // replaces (and closes) the previous texture under this id
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }
}
