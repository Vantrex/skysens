package de.vantrex.skysens.client.features.visuals.preview;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.client.features.visuals.render.InventoryPreviewScale;
import de.vantrex.skysens.client.ui.preview.PreviewBox;
import de.vantrex.skysens.client.ui.preview.SectionPreview;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.UiText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Supplier;

/**
 * Preview of the Player Scale section (T067): the own model with its final per-axis scale ("Own scale" times "Own
 * X/Y/Z") standing on a row of grass blocks. The model is fitted into the box with T066's fit
 * ({@link InventoryPreviewScale#fit}) and the blocks are drawn with the same pixels per block, so the blocks show the
 * size: a 3x player stands on small blocks, a 0.1x player on big ones. Drag to rotate (view state only). While player
 * scaling is off the model is drawn at 1, as in the game.
 */
public class ScalePreview implements SectionPreview {

    /** Base scale handed to the fit; large, so the fit always decides (it never grows past the base). */
    private static final float FIT_BASE = 10_000f;
    /** The grass row is one block high but takes at most this share of the box (it is cut off below). */
    private static final float MAX_FLOOR_SHARE = 0.25f;
    /** Floor share when one block is wider than the box. */
    private static final float MAX_FLOOR_SHARE_BIG_BLOCK = 0.5f;
    /** "Drag to rotate" on the sky. */
    private static final int HINT_COLOUR = 0xCC1E2A44;
    private static final float DRAG_DEGREES_PER_UNIT = 1.5f;

    /** Own skin while there is no player (title screen): looked up once per game, default skin until loaded. */
    private static Supplier<PlayerSkin> offlineSkin;

    private float yaw = -25f;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;

    @Override
    public int height(int width) {
        return Math.round(width * 1.1f);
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
        PreviewScenery.sky(g, x, y, width, height);
        PreviewBox box = PreviewBox.of(g, x, y, width, height);
        if (box.isEmpty()) {
            return;
        }
        PlayerScaleAccordion cfg = SkysensConfig.getInstance().visualsCategory.playerScale;
        float ox = cfg.enabled ? cfg.ownX() : 1f;
        float oy = cfg.enabled ? cfg.ownY() : 1f;
        float oz = cfg.enabled ? cfg.ownZ() : 1f;

        // the grass row takes one block's height at the bottom, at most a quarter of the box: fit once to learn the
        // block size, then fit the model into the space above the floor
        int maxFloor = Math.round(box.height() * MAX_FLOOR_SHARE);
        float firstPpb = pixelsPerBlock(ox, oy, oz, box.width(), box.height() - maxFloor);
        if (firstPpb > box.width()) {
            // one block is wider than the box (tiny player): show more of it, so its grass edge and dirt are seen
            maxFloor = Math.round(box.height() * MAX_FLOOR_SHARE_BIG_BLOCK);
            firstPpb = pixelsPerBlock(ox, oy, oz, box.width(), box.height() - maxFloor);
        }
        int floor = Math.min(maxFloor, Math.round(firstPpb));
        float ppb = pixelsPerBlock(ox, oy, oz, box.width(), box.height() - floor);

        PlayerSkin own = ownSkin();
        g.guiRenderState.addPicturesInPictureState(new ScalePreviewState(
                own.body().texturePath(), own.model() == PlayerModelType.SLIM, ox, oy, oz, floor / ppb, yaw,
                box.x0(), box.y0(), box.x1(), box.y1(), ppb, box.scissor()));

        // the blocks have the model's pixels per block, so they are the size reference
        float f = box.width() / (float) width; // GUI pixels per virtual unit
        PreviewScenery.grassRow(g, x, width, y + height - floor / f, y + height, ppb / f);
        if (RenderUtil.inside(mouseX, mouseY, x, y, width, height)) {
            UiText.drawCentered(g, "Drag to rotate", x + width / 2, y + 3, HINT_COLOUR);
        }
    }

    /** Pixels per block (GUI units) with which the own model fits the box: T066's fit, per block instead of height. */
    private static float pixelsPerBlock(float ox, float oy, float oz, int width, int height) {
        return Math.max(0.01f, InventoryPreviewScale.fit(ox, oy, oz, width, height, FIT_BASE).scale() / oy);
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

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return button == 0 && RenderUtil.inside(mx, my, boxX, boxY, boxW, boxH);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        yaw = (yaw + (float) dx * DRAG_DEGREES_PER_UNIT) % 360f;
        return true;
    }
}
