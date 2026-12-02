package de.vantrex.skysens.client.core.feature;

import net.minecraft.client.renderer.fog.FogData;

/**
 * Changes the fog the renderer computes for the current frame. Render-side only: implementations may change the
 * {@link FogData} values and skip drawing the sky, nothing else.
 */
public interface FogFeature extends Feature {

    /**
     * Called after vanilla filled {@code data} for normal (atmospheric) fog, i.e. not under water, in lava or powder
     * snow and not with blindness or darkness: vanilla picks those environments first and this is never called then.
     */
    default void atmosphericFog$Tail(FogData data) {
    }

    /**
     * Whether to skip the sky pass (sky disc, sun, moon, stars, sunrise) this frame, like vanilla does with blindness.
     * The area then keeps the clear colour, which is the fog colour.
     *
     * @param data the fog data of the frame being rendered
     */
    default boolean hideSky(FogData data) {
        return false;
    }

}
