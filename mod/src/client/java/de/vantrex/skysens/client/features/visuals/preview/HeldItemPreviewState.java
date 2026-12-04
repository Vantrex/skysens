package de.vantrex.skysens.client.features.visuals.preview;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * One frame of the held item preview (T067), drawn by {@link HeldItemPreviewRenderer}. Coordinates are GUI
 * coordinates; the renderer sets its own first-person projection, so {@link #scale()} is unused.
 */
public record HeldItemPreviewState(ItemStack stack, HumanoidArm arm, int x0, int y0, int x1, int y1,
                                   ScreenRectangle scissorArea, ScreenRectangle bounds)
        implements PictureInPictureRenderState {

    public HeldItemPreviewState(ItemStack stack, HumanoidArm arm, int x0, int y0, int x1, int y1,
                                ScreenRectangle scissorArea) {
        this(stack, arm, x0, y0, x1, y1, scissorArea, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
    }

    @Override
    public float scale() {
        return 1f;
    }
}
