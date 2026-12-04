package de.vantrex.skysens.client.features.visuals.preview;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.ui.preview.PreviewBox;
import de.vantrex.skysens.client.ui.preview.SectionPreview;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.ui.widget.OptionWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Preview of the Held Item section (T067): the first-person view of the held item with the current transform, for
 * the right or the left hand. The item is the one in the main hand, or a diamond sword when the hand is empty or
 * there is no player. The hand switch is view state only.
 */
public class HeldItemPreview implements SectionPreview {

    private static final int SWITCH_H = 14;
    private static final int SWITCH_GAP = 4;
    /** Dark text on the sky backdrop. */
    private static final int NO_WORLD_COLOUR = 0xFF1E2A44;
    private static final String NO_WORLD = "Join a world to see the item: items can't be drawn before that";

    private HumanoidArm arm = defaultArm();
    private int switchX;
    private int switchY;
    private int switchW;

    private static HumanoidArm defaultArm() {
        Minecraft mc = Minecraft.getInstance();
        return mc.options == null ? HumanoidArm.RIGHT : mc.options.mainHand().get();
    }

    /** Box height for a width: the window's aspect, so the box shows what the screen shows. */
    private static int boxHeight(int width) {
        var window = Minecraft.getInstance().getWindow();
        float aspect = window.getHeight() <= 0 ? 0.5625f : (float) window.getHeight() / Math.max(1, window.getWidth());
        return Math.round(width * Mth.clamp(aspect, 0.4f, 1f));
    }

    @Override
    public int height(int width) {
        return SWITCH_H + SWITCH_GAP + boxHeight(width);
    }

    @Override
    public String note() {
        return SkysensConfig.getInstance().visualsCategory.heldItem.enabled ? null : "Off: the default position";
    }

    @Override
    public void render(GuiGraphicsExtractor g, int x, int y, int width, int height, int mouseX, int mouseY) {
        renderSwitch(g, x, y, width, mouseX, mouseY);
        int by = y + SWITCH_H + SWITCH_GAP;
        int bh = height - SWITCH_H - SWITCH_GAP;
        WorldViewSnapshot view = WorldViewSnapshot.getInstance();
        view.request();
        if (view.isAvailable()) {
            // the current world view without the hand; render targets are stored bottom-up, so flip V
            g.blit(RenderPipelines.GUI_TEXTURED, WorldViewSnapshot.TEXTURE_ID, x, by, 0f, view.height(), width, bh,
                    view.width(), -view.height(), view.width(), view.height());
        } else {
            PreviewScenery.sky(g, x, by, width, bh);
        }
        ItemStack item = item();
        if (item == null) {
            int ty = by + bh / 2 - UiText.lineHeight();
            for (var line : UiText.wrap(NO_WORLD, width - 8)) {
                UiText.drawLine(g, line, x + 4, ty, NO_WORLD_COLOUR);
                ty += UiText.lineHeight() + 1;
            }
            return;
        }
        PreviewBox box = PreviewBox.of(g, x, by, width, bh);
        if (box.isEmpty()) {
            return;
        }
        g.guiRenderState.addPicturesInPictureState(
                new HeldItemPreviewState(item, arm, box.x0(), box.y0(), box.x1(), box.y1(), box.scissor()));
    }

    /**
     * The main hand item, or a diamond sword when the hand is empty. Null without a world: item components are only
     * bound once a world is joined, so no item stack can be made on the title screen.
     */
    private static ItemStack item() {
        var player = Minecraft.getInstance().player;
        ItemStack held = player == null ? ItemStack.EMPTY : player.getMainHandItem();
        if (!held.isEmpty()) {
            return held;
        }
        return Items.DIAMOND_SWORD.builtInRegistryHolder().areComponentsBound() ? new ItemStack(Items.DIAMOND_SWORD) : null;
    }

    /** "Left | Right" segmented switch. */
    private void renderSwitch(GuiGraphicsExtractor g, int x, int y, int width, int mouseX, int mouseY) {
        switchX = x;
        switchY = y;
        switchW = width;
        RenderUtil.roundedRect(g, x, y, width, SWITCH_H, 4, Theme.TRACK);
        int half = width / 2;
        for (HumanoidArm side : HumanoidArm.values()) {
            int sx = side == HumanoidArm.LEFT ? x : x + half;
            int sw = side == HumanoidArm.LEFT ? half : width - half;
            boolean selected = side == arm;
            boolean hovered = RenderUtil.inside(mouseX, mouseY, sx, y, sw, SWITCH_H);
            if (selected) {
                RenderUtil.roundedRect(g, sx + 1, y + 1, sw - 2, SWITCH_H - 2, 3, Theme.ACCENT_SOFT);
            }
            String label = side == HumanoidArm.LEFT ? "Left hand" : "Right hand";
            int colour = selected ? Theme.ACCENT : hovered ? Theme.TEXT : Theme.TEXT_MUTED;
            UiText.drawCentered(g, UiText.ellipsize(label, sw - 4), sx + sw / 2,
                    y + (SWITCH_H - UiText.lineHeight()) / 2 + 1, colour);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && RenderUtil.inside(mx, my, switchX, switchY, switchW, SWITCH_H)) {
            HumanoidArm clicked = mx < switchX + switchW / 2.0 ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
            if (clicked != arm) {
                arm = clicked;
                OptionWidget.playClick();
            }
        }
        return false;
    }
}
