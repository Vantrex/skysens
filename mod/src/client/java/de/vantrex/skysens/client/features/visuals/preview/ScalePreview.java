package de.vantrex.skysens.client.features.visuals.preview;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.client.features.visuals.render.InventoryPreviewScale;
import de.vantrex.skysens.client.ui.preview.PreviewBox;
import de.vantrex.skysens.client.ui.preview.SectionPreview;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.widget.OptionWidget;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiScale;
import de.vantrex.skysens.client.ui.render.UiText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Preview of the Player Scale section (T067, studio look T068): the own model with its final per-axis scale ("Own
 * scale" times "Own X/Y/Z") in a dark studio ({@link StudioScenery}) on a glowing floor disc, with a size readout.
 * <p>
 * The model is fitted into the box with T066's fit ({@link InventoryPreviewScale#fit}). Scale changes animate
 * smoothly, the disc pulses when a value changes, the model breathes and turns slowly when left alone. Drag to rotate,
 * scroll to zoom (may crop), double-click or the reset button to restore the fitted view. All of it is view state of
 * this instance; the config is only read. While player scaling is off the model is drawn at 1, as in the game.
 * Animation runs off the clock inside {@link #render}, so nothing runs while the preview is not drawn.
 */
public class ScalePreview implements SectionPreview {

    /** Base scale handed to the fit; large, so the fit always decides (it never grows past the base). */
    private static final float FIT_BASE = 10_000f;
    /** The player renderer draws the model at 15/16, so it is 1.875 blocks tall (hitbox 1.8). */
    static final float MODEL_SCALE = 0.9375f;
    private static final float HITBOX_HEIGHT = 1.8f;
    private static final float HITBOX_WIDTH = 0.6f;
    /** Room below the feet (floor disc, width readout) and above the head, as a share of the box height. */
    private static final float FLOOR_SHARE = 0.17f;
    private static final float TOP_SHARE = 0.10f;

    private static final float DEFAULT_YAW = -25f;
    private static final float DRAG_DEGREES_PER_UNIT = 1.5f;
    /** Idle turn after this long without interaction, in degrees per second. */
    private static final long IDLE_AFTER_MS = 2500;
    private static final float IDLE_DEGREES_PER_SECOND = 14f;
    private static final float MIN_ZOOM = 1f;
    private static final float MAX_ZOOM = 4f;
    private static final float ZOOM_STEP = 1.18f;
    /** Time constants of the smoothing (ms): scale values, zoom. */
    private static final float SCALE_TAU_MS = 90f;
    private static final float ZOOM_TAU_MS = 70f;
    private static final long PULSE_MS = 700;
    private static final long DOUBLE_CLICK_MS = 350;
    /** A frame gap longer than this means the preview was not shown: snap instead of animating. */
    private static final long MAX_FRAME_GAP_MS = 250;

    private static final int RESET_W = 30;
    private static final int RESET_H = 11;
    private static final int TEXT_COLOUR = 0xE6FFFFFF;
    private static final int TEXT_FAINT = 0x99FFFFFF;
    private static final int LINE_COLOUR = 0xB3FFFFFF;

    /** Own skin while there is no player (title screen): looked up once per game, default skin until loaded. */
    private static Supplier<PlayerSkin> offlineSkin;

    private float yaw = DEFAULT_YAW;
    private float zoom = 1f;
    private float zoomTarget = 1f;
    private float shownX = Float.NaN;
    private float shownY;
    private float shownZ;
    private float lastTargetX = Float.NaN;
    private float lastTargetY;
    private float lastTargetZ;
    private long lastFrame;
    private long lastInteraction;
    private long pulseStart = Long.MIN_VALUE / 2;
    private long lastClick;
    private boolean dragging;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;

    @Override
    public int height(int width) {
        return Math.round(width * 1.15f);
    }

    @Override
    public String note() {
        return SkysensConfig.getInstance().visualsCategory.playerScale.enabled ? null : "Off: you are normal size";
    }

    @Override
    public void render(GuiGraphicsExtractor g, int x, int y, int width, int height, int mouseX, int mouseY) {
        boxX = x;
        boxY = y;
        boxW = width;
        boxH = height;
        PreviewBox box = PreviewBox.of(g, x, y, width, height);
        long now = Util.getMillis();
        float seconds = (now % 3_600_000L) / 1000f;
        int accent = Theme.ACCENT & 0xFFFFFF;
        float f = UiScale.factor(); // GUI pixels per virtual unit

        StudioScenery.backdrop(g, x, y, width, height, box.width(), box.height(),
                Math.round(Theme.CARD_RADIUS * f), accent);
        if (box.isEmpty()) {
            return;
        }
        StudioScenery.driftingLight(g, x, y, width, height, seconds, accent);

        // targets and smoothing
        PlayerScaleAccordion cfg = SkysensConfig.getInstance().visualsCategory.playerScale;
        float tx = cfg.enabled ? cfg.ownX() : 1f;
        float ty = cfg.enabled ? cfg.ownY() : 1f;
        float tz = cfg.enabled ? cfg.ownZ() : 1f;
        long gap = now - lastFrame;
        lastFrame = now;
        boolean fresh = Float.isNaN(shownX) || gap > MAX_FRAME_GAP_MS;
        if (!Float.isNaN(lastTargetX) && (tx != lastTargetX || ty != lastTargetY || tz != lastTargetZ)) {
            pulseStart = now;
        }
        lastTargetX = tx;
        lastTargetY = ty;
        lastTargetZ = tz;
        if (fresh) {
            shownX = tx;
            shownY = ty;
            shownZ = tz;
            zoom = zoomTarget;
            lastInteraction = now;
        } else {
            float k = 1f - (float) Math.exp(-gap / SCALE_TAU_MS);
            shownX = approach(shownX, tx, k);
            shownY = approach(shownY, ty, k);
            shownZ = approach(shownZ, tz, k);
            zoom = approach(zoom, zoomTarget, 1f - (float) Math.exp(-gap / ZOOM_TAU_MS));
            if (!dragging && now - lastInteraction > IDLE_AFTER_MS) {
                yaw = (yaw + IDLE_DEGREES_PER_SECOND * gap / 1000f) % 360f;
            }
        }

        // fit (GUI pixels): the model into the space between the top margin and the floor, then zoom about the
        // model's middle, so zooming in crops evenly and zoom 1 is exactly the fit
        int floorPx = Math.round(box.height() * FLOOR_SHARE);
        int topPx = Math.round(box.height() * TOP_SHARE);
        float ppb = pixelsPerBlock(shownX, shownY, shownZ, box.width(), box.height() - floorPx - topPx);
        float modelH = 2f * MODEL_SCALE * shownY; // blocks, feet to top of the head
        float middle = floorPx + modelH * ppb / 2f;
        float zppb = ppb * zoom;
        float baselinePx = middle - modelH * zppb / 2f;

        // floor disc, its pulse and the shadow, under the feet (virtual units)
        float cx = x + width / 2f;
        float feetY = y + height - baselinePx / f;
        float footprint = Math.max(0.5f * shownX, 0.25f * shownZ) * MODEL_SCALE * zppb / f;
        float pulse = pulse(now);
        float discW = Math.min(width * 0.86f, Math.max(width * 0.62f, footprint * 3.2f));
        StudioScenery.floor(g, cx, feetY, discW, discW * 0.24f, zppb / f, pulse, accent);
        StudioScenery.glow(g, cx, feetY, footprint * 2.6f, footprint * 0.7f, ARGB.color(190, 0x000000));

        PlayerSkin own = ownSkin();
        g.guiRenderState.addPicturesInPictureState(new ScalePreviewState(
                own.body().texturePath(), own.model() == PlayerModelType.SLIM, shownX, shownY, shownZ,
                baselinePx / zppb, yaw, now / 50f, box.x0(), box.y0(), box.x1(), box.y1(), zppb, box.scissor()));

        StudioScenery.particles(g, x, y, width, height, seconds, accent);
        renderReadout(g, x, y, width, height, cx, feetY, modelH * zppb / f, footprint, tx, ty, tz);

        boolean inside = RenderUtil.inside(mouseX, mouseY, x, y, width, height);
        renderReset(g, mouseX, mouseY, inside);
        if (inside && !dragging) {
            UiText.drawCentered(g, UiText.ellipsize("Drag to turn, scroll to zoom", width - RESET_W - 12),
                    x + (width - RESET_W - 4) / 2, y + 4, TEXT_FAINT);
        }
    }

    /**
     * Measuring line next to the model (height in blocks, before and after the scale) and the X/Z width under the
     * floor disc. Labels use the target values, the line follows the animated model.
     */
    private void renderReadout(GuiGraphicsExtractor g, int x, int y, int width, int height, float cx, float feetY,
                               float modelHeight, float footprint, float tx, float ty, float tz) {
        int lh = UiText.lineHeight();
        String heightLabel = change(HITBOX_HEIGHT, HITBOX_HEIGHT * ty) + " blocks";
        int labelW = UiText.width(heightLabel);

        // the label sits above the line's top end, below the reset button
        int top = Math.round(Math.max(y + 4f + RESET_H + 4f + lh + 2f, feetY - modelHeight));
        int bottom = Math.round(Math.min(y + height - 3f, feetY));
        if (bottom - top >= 6) {
            int lineX = Math.round(cx + footprint * 1.35f + 6f);
            boolean right = lineX + 8 <= x + width - 4;
            if (!right) {
                lineX = Math.round(cx - footprint * 1.35f - 6f);
            }
            lineX = Mth.clamp(lineX, x + 4, x + width - 5);
            g.fill(lineX, top, lineX + 1, bottom, LINE_COLOUR);
            g.fill(lineX - 2, top, lineX + 3, top + 1, LINE_COLOUR);
            g.fill(lineX - 2, bottom - 1, lineX + 3, bottom, LINE_COLOUR);
            int labelX = Mth.clamp(right ? lineX - labelW + 3 : lineX - 2, x + 3, x + width - 3 - labelW);
            UiText.draw(g, heightLabel, labelX, top - lh - 2, TEXT_COLOUR);
        }

        String widthLabel = "X " + change(HITBOX_WIDTH, HITBOX_WIDTH * tx) + "   Z " + change(HITBOX_WIDTH, HITBOX_WIDTH * tz);
        UiText.drawCentered(g, UiText.ellipsize(widthLabel, width - 6), Math.round(cx), y + height - lh - 3, TEXT_FAINT);
    }

    private void renderReset(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean insidePreview) {
        int rx = boxX + boxW - RESET_W - 4;
        int ry = boxY + 4;
        boolean hover = RenderUtil.inside(mouseX, mouseY, rx, ry, RESET_W, RESET_H);
        int bg = hover ? 0x55FFFFFF : insidePreview ? 0x30FFFFFF : 0x1CFFFFFF;
        RenderUtil.roundedRect(g, rx, ry, RESET_W, RESET_H, RESET_H / 2, bg);
        UiText.drawCentered(g, "Reset", rx + RESET_W / 2, ry + (RESET_H - UiText.lineHeight()) / 2 + 1,
                hover ? 0xFFFFFFFF : TEXT_FAINT);
    }

    /** 1 right after a value changed, easing out to 0. */
    private float pulse(long now) {
        float t = (now - pulseStart) / (float) PULSE_MS;
        if (t >= 1f || t < 0f) {
            return 0f;
        }
        float e = 1f - t;
        return e * e;
    }

    private static float approach(float from, float to, float k) {
        float next = from + (to - from) * k;
        return Math.abs(next - to) < 1e-4f ? to : next;
    }

    /** "1.8" when unchanged, else "1.8 → 5.4". */
    private static String change(float base, float now) {
        String b = number(base);
        String n = number(now);
        return b.equals(n) ? b : b + " → " + n;
    }

    private static String number(float v) {
        String s = String.format(Locale.ROOT, v >= 10f ? "%.1f" : "%.2f", v);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s;
    }

    /** Pixels per block (GUI units) with which the own model fits the box: T066's fit, per block instead of height. */
    private static float pixelsPerBlock(float x, float y, float z, int boxWidth, int boxHeight) {
        InventoryPreviewScale.Result fit = InventoryPreviewScale.fit(x, y, z, boxWidth, Math.max(1, boxHeight), FIT_BASE);
        return Math.max(0.01f, fit.scale() / y);
    }

    /** The player's skin; without a world the account's skin (default skin until it is loaded). */
    private static PlayerSkin ownSkin() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            return mc.player.getSkin();
        }
        if (offlineSkin == null) {
            offlineSkin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        }
        PlayerSkin skin = offlineSkin.get();
        return skin == null ? DefaultPlayerSkin.get(mc.getGameProfile()) : skin;
    }

    private void resetView() {
        yaw = DEFAULT_YAW;
        zoomTarget = 1f;
        lastInteraction = Util.getMillis();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0 || !RenderUtil.inside(mx, my, boxX, boxY, boxW, boxH)) {
            return false;
        }
        long now = Util.getMillis();
        lastInteraction = now;
        if (RenderUtil.inside(mx, my, boxX + boxW - RESET_W - 4, boxY + 4, RESET_W, RESET_H)) {
            resetView();
            OptionWidget.playClick();
            return false;
        }
        if (now - lastClick < DOUBLE_CLICK_MS) {
            resetView();
            lastClick = 0;
            return false;
        }
        lastClick = now;
        dragging = true;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        yaw = (yaw + (float) dx * DRAG_DEGREES_PER_UNIT) % 360f;
        lastInteraction = Util.getMillis();
        return true;
    }

    @Override
    public void mouseReleased(double mx, double my, int button) {
        dragging = false;
        lastInteraction = Util.getMillis();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollY) {
        if (!RenderUtil.inside(mx, my, boxX, boxY, boxW, boxH) || scrollY == 0) {
            return false;
        }
        zoomTarget = Mth.clamp(zoomTarget * (float) Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, MAX_ZOOM);
        lastInteraction = Util.getMillis();
        return true;
    }
}
