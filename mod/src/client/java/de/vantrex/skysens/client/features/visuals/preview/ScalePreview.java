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
 * The model is drawn true to a block ruler (T071): the view is sized for a default player, so a smaller scale shows
 * a smaller model against the same ruler and floor grid. Only when the model would leave the box (T066's fit,
 * {@link InventoryPreviewScale#fit}) does the view zoom out, following the animated model so it never jumps. Scale
 * changes animate smoothly, the disc pulses when a value changes, the model breathes and turns slowly when left alone.
 * Drag to rotate, scroll to zoom (may crop), double-click or the reset button to restore the adaptive view. All of it
 * is view state of this instance; the config is only read. While player scaling is off the model is drawn at 1, as in
 * the game. Animation runs off the clock inside {@link #render}, so nothing runs while the preview is not drawn.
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
    /** Ruler ticks (blocks, nested: each a multiple of the one before) and the ones with numbers. */
    private static final float[] TICK_STEPS = {0.5f, 1f, 2f, 4f, 8f};
    private static final float[] LABEL_STEPS = {1f, 2f, 4f, 8f};
    /** Ticks closer than this (virtual units) are hidden; they fade in over the same distance. */
    private static final float TICK_MIN_GAP = 3f;
    /** The ruler starts this far below the box's top, under the row of the Reset pill and the hover hint. */
    private static final int RULER_TOP = 4 + RESET_H + 3;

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

        // scale of the view (GUI pixels per block): sized for a default player; zoomed out only as far as the
        // (animated) model needs to stay inside the box, so it follows the model smoothly. Then the user's zoom about
        // the model's middle (zoom 1 = this adaptive view). Ruler, floor grid and model all use the same zppb.
        int floorPx = Math.round(box.height() * FLOOR_SHARE);
        // room above the head for the Reset row and the height label, so the label never lands on the model
        int topPx = Math.max(Math.round(box.height() * TOP_SHARE),
                Math.round((RULER_TOP + UiText.lineHeight() + 3) * f));
        int fitW = box.width() - 2 * Math.round(rulerGutter() * f);
        int fitH = box.height() - floorPx - topPx;
        float ppb = Math.min(pixelsPerBlock(1f, 1f, 1f, fitW, fitH),
                pixelsPerBlock(shownX, shownY, shownZ, fitW, fitH));
        float modelH = 2f * MODEL_SCALE * shownY; // blocks, feet to top of the head
        float middle = floorPx + modelH * ppb / 2f;
        float zppb = ppb * zoom;
        float baselinePx = middle - modelH * zppb / 2f;

        // floor disc, its pulse and the shadow, under the feet (virtual units)
        float cx = x + width / 2f;
        float feetY = y + height - baselinePx / f;
        float block = zppb / f; // one block in virtual units
        float footprint = Math.max(0.5f * shownX, 0.25f * shownZ) * MODEL_SCALE * block;
        float pulse = pulse(now);
        float discW = Math.min(width * 0.86f, Math.max(width * 0.62f, footprint * 3.2f));
        StudioScenery.floor(g, cx, feetY, discW, discW * 0.24f, block, pulse, accent);
        StudioScenery.glow(g, cx, feetY, footprint * 2.6f, footprint * 0.7f, ARGB.color(190, 0x000000));

        PlayerSkin own = ownSkin();
        g.guiRenderState.addPicturesInPictureState(new ScalePreviewState(
                own.body().texturePath(), own.model() == PlayerModelType.SLIM, shownX, shownY, shownZ,
                baselinePx / zppb, yaw, now / 50f, box.x0(), box.y0(), box.x1(), box.y1(), zppb, box.scissor()));

        StudioScenery.particles(g, x, y, width, height, seconds, accent);
        renderRuler(g, x, y, height, cx, feetY, block, accent, ty);
        renderWidthReadout(g, x, y, width, height, cx, feetY, modelH * block, tx, tz);

        boolean inside = RenderUtil.inside(mouseX, mouseY, x, y, width, height);
        renderReset(g, mouseX, mouseY, inside);
        if (inside && !dragging) {
            UiText.drawCentered(g, UiText.ellipsize("Drag to turn, scroll to zoom", width - RESET_W - 12),
                    x + (width - RESET_W - 4) / 2, y + 4, TEXT_FAINT);
        }
    }

    /**
     * The block ruler along the left edge (T071): it starts at the floor, has ticks every half block and numbers at
     * whole blocks, both thinned out smoothly (fading, never popping) when the view zooms out, and a marker at the
     * model's height (the hitbox, as in the game) with its label, e.g. "0.9 blocks". The marker follows the animated
     * model, the label shows the target value. One block is {@code block} virtual units, as for the model and grid.
     */
    private void renderRuler(GuiGraphicsExtractor g, int x, int y, int height, float cx, float feetY, float block,
                             int accent, float ty) {
        int lh = UiText.lineHeight();
        int lineX = x + rulerGutter() - 4;
        int top = y + RULER_TOP;
        int bottom = Math.round(Math.min(feetY, y + height - 3f));
        if (bottom - top < 6 || block <= 0f) {
            return;
        }
        g.fill(lineX, top, lineX + 1, bottom, LINE_COLOUR);
        int maxValue = (int) Math.ceil((feetY - top) / (block * TICK_STEPS[0])) + 1;
        for (int i = 1; i <= maxValue; i++) {
            float value = i * TICK_STEPS[0];
            int ty0 = Math.round(feetY - value * block);
            if (ty0 < top || ty0 > bottom) {
                continue;
            }
            float tick = levelAlpha(value, TICK_STEPS, block, TICK_MIN_GAP, TICK_MIN_GAP);
            if (tick > 0.02f) {
                boolean whole = value == Math.rint(value);
                g.fill(lineX - (whole ? 2 : 0), ty0, lineX + (whole ? 4 : 3), ty0 + 1,
                        ARGB.color(Math.round(ARGB.alpha(LINE_COLOUR) * tick), LINE_COLOUR & 0xFFFFFF));
            }
            float label = levelAlpha(value, LABEL_STEPS, block, lh * 1.1f, lh * 0.9f);
            int alpha = Math.round(ARGB.alpha(TEXT_FAINT) * label);
            if (alpha >= 8 && ty0 - lh / 2 >= top - 1) {
                UiText.drawRight(g, Integer.toString((int) value), lineX - 3, ty0 - lh / 2,
                        ARGB.color(alpha, TEXT_FAINT & 0xFFFFFF));
            }
        }

        // the model's height: a marker across to the model and the value above it
        int markerColour = ARGB.color(235, accent);
        String heightLabel = number(HITBOX_HEIGHT * ty) + " blocks";
        float modelTop = feetY - HITBOX_HEIGHT * shownY * block;
        if (modelTop < top) {
            // zoomed in past the head: the value at the top, on a dark pill since it lies over the model
            String up = "↑ " + heightLabel;
            RenderUtil.roundedRect(g, lineX + 2, top - 1, UiText.width(up) + 5, lh + 2, (lh + 2) / 2, 0xB0000000);
            UiText.draw(g, up, lineX + 5, top, TEXT_COLOUR);
            return;
        }
        int my = Math.round(Math.min(modelTop, bottom));
        float head = (float) Math.hypot(0.25f * shownX, 0.25f * shownZ) * MODEL_SCALE * block;
        int markerEnd = Math.max(lineX + 6, Math.round(cx - head - 2f));
        g.fill(lineX - 2, my, lineX + 4, my + 1, markerColour);
        for (int mx = lineX + 6; mx < markerEnd; mx += 4) { // dashed guide to the model
            g.fill(mx, my, Math.min(mx + 2, markerEnd), my + 1, ARGB.color(150, accent));
        }
        // above the head (the model is 15/16 of 2 blocks tall, a little more than the hitbox), so it never covers it
        float headTop = feetY - 2f * MODEL_SCALE * shownY * block;
        int labelY = Math.max(top, Math.min(my, Math.round(headTop)) - lh - 1);
        UiText.draw(g, heightLabel, lineX + 4, labelY, TEXT_COLOUR);
    }

    /**
     * How visible the ruler mark at {@code value} is: the finest step of {@code steps} it lies on that is at least
     * {@code minGap} apart (in virtual units), fading in over {@code fade}. Nested steps, so fewer marks stay a subset.
     */
    private static float levelAlpha(float value, float[] steps, float block, float minGap, float fade) {
        float best = 0f;
        for (float step : steps) {
            float q = value / step;
            if (Math.abs(q - Math.rint(q)) < 1e-3f) {
                best = Math.max(best, Mth.clamp((step * block - minGap) / fade, 0f, 1f));
            }
        }
        return best;
    }

    /** Width reserved for the ruler on each side of the model (virtual units), so the model never covers it. */
    private static int rulerGutter() {
        return UiText.width("88") + 10;
    }

    /**
     * The X/Z width under the floor disc. Fades out while the (zoomed) model reaches down into its row, so it never
     * covers the model.
     */
    private void renderWidthReadout(GuiGraphicsExtractor g, int x, int y, int width, int height, float cx,
                                    float feetY, float modelHeight, float tx, float tz) {
        int lh = UiText.lineHeight();
        int rowY = y + height - lh - 3;
        // the model covers feetY - modelHeight .. feetY; the row is rowY .. rowY + lh
        float overlap = Math.min(feetY, rowY + lh + 2f) - Math.max(feetY - modelHeight, rowY - 2f);
        float visible = Mth.clamp(1f - overlap / 4f, 0f, 1f);
        int alpha = Math.round(ARGB.alpha(TEXT_FAINT) * visible);
        if (alpha < 8) {
            return;
        }
        String widthLabel = "X " + change(HITBOX_WIDTH, HITBOX_WIDTH * tx) + "   Z " + change(HITBOX_WIDTH, HITBOX_WIDTH * tz);
        UiText.drawCentered(g, UiText.ellipsize(widthLabel, width - 6), Math.round(cx), rowY,
                ARGB.color(alpha, TEXT_FAINT & 0xFFFFFF));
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
