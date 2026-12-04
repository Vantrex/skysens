package de.vantrex.skysens.client.core.feature;

import de.vantrex.skysens.client.skyblock.entity.EntityClassifier;
import net.minecraft.world.entity.Entity;

public interface EntityRenderFeature extends Feature {

    default float getModelScale(Entity entity, EntityClassifier.Kind kind) {
        return 1f;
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
