package de.vantrex.skysens.client.core.feature;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;

/**
 * Changes the fog the renderer computes for the current frame. Render-side only: implementations may change the
 * {@link FogData} values, skip drawing the sky and report a distance beyond which nothing needs drawing, nothing else.
 */
public interface FogFeature extends Feature {

    /**
     * Called after vanilla filled {@code data} for normal (atmospheric) fog, i.e. not under water, in lava or powder
     * snow and not with blindness or darkness: vanilla picks those environments first and this is never called then.
     * Only called while {@link #isActive()}.
     *
     * @param data      the fog data of the frame, holding the vanilla values
     * @param level     the level being rendered, for its time of day and light
     * @param camera    the camera of the frame, for its block position
     * @param rainLevel the level's rain level for this frame, 0 (dry) to 1 (full rain)
     */
    default void atmosphericFog$Tail(FogData data, ClientLevel level, Camera camera, float rainLevel) {
    }

    /**
     * Called at the end of {@code FogRenderer.setupFog} for every frame, whichever environment was used and
     * <b>regardless of {@link #isActive()}</b>, so a feature can reset its per-frame state. {@code data} is the
     * object {@link #atmosphericFog$Tail} received if it ran this frame, otherwise a different (vanilla) one.
     */
    default void fogComputed(FogData data) {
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

    /**
     * Distance in blocks from the camera beyond which everything is fully hidden by this feature's fog, or a negative
     * value when nothing may be culled. Terrain, entities and block entities farther away are not drawn. Called per
     * entity, so implementations return a value cached per frame (see {@link #fogComputed}).
     */
    default float cullDistance() {
        return -1f;
    }

}
