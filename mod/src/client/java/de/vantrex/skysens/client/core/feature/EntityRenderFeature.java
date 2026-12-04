package de.vantrex.skysens.client.core.feature;

import de.vantrex.skysens.client.skyblock.entity.EntityClassifier;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

public interface EntityRenderFeature extends Feature {

    /**
     * Uniform model scale. For a non-uniform shape this is the height factor: it also scales the shadow and, with
     * {@link #scaleNameTag}, the name tag (position and size).
     */
    default float getModelScale(Entity entity, EntityClassifier.Kind kind) {
        return 1f;
    }

    /**
     * Width and depth of a living entity's model relative to {@link #getModelScale}, in the model's own frame (so the
     * shape turns with the body): multiply {@code shape.x} (shoulder to shoulder) and {@code shape.z} (front to back)
     * into the given vector. {@code shape.y} stays 1. Render thread only; must not allocate.
     */
    default void multiplyModelShape(Entity entity, EntityClassifier.Kind kind, Vector3f shape) {
    }

    default boolean scaleNameTag(Entity entity, EntityClassifier.Kind kind) {
        return false;
    }

    /**
     * @return true to let the local player's own name tag show when they are rendered (third person), which vanilla
     * suppresses because the player is the camera entity.
     */
    default boolean showOwnNameTag() {
        return false;
    }

    default boolean shouldHide(Entity entity, EntityClassifier.Kind kind) {
        return false;
    }

}
