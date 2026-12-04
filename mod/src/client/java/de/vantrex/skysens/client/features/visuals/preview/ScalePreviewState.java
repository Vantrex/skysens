package de.vantrex.skysens.client.features.visuals.preview;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.resources.Identifier;

/**
 * One frame of the own-scale preview (T067/T068), drawn by {@link ScalePreviewRenderer}: the own model with its
 * per-axis scale, centred, standing on the floor line, in its idle (breathing) pose.
 *
 * @param ownX     own width, height and depth (the final per-axis scale)
 * @param baseline height of the floor line above the box's bottom edge, in blocks
 * @param yaw      rotation of the model in degrees (0 = facing the viewer)
 * @param ageTicks clock in ticks (fractional) for the idle arm sway, as the game's living-entity idle animation
 * @param scale    pixels (GUI units) per block
 */
public record ScalePreviewState(Identifier skin, boolean slim, float ownX, float ownY, float ownZ, float baseline,
                                float yaw, float ageTicks, int x0, int y0, int x1, int y1, float scale,
                                ScreenRectangle scissorArea, ScreenRectangle bounds) implements PictureInPictureRenderState {

    @SuppressWarnings("java:S107")
    public ScalePreviewState(Identifier skin, boolean slim, float ownX, float ownY, float ownZ, float baseline,
                             float yaw, float ageTicks, int x0, int y0, int x1, int y1, float scale,
                             ScreenRectangle scissorArea) {
        this(skin, slim, ownX, ownY, ownZ, baseline, yaw, ageTicks, x0, y0, x1, y1, scale, scissorArea,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
    }
}
