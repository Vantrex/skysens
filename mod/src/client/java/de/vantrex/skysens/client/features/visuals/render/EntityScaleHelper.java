package de.vantrex.skysens.client.features.visuals.render;

import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.skyblock.entity.EntityClassifier;
import lombok.experimental.UtilityClass;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

@UtilityClass
public class EntityScaleHelper {

    /** Render thread only: the per-axis factors of the entity being extracted. */
    private final Vector3f SHAPE = new Vector3f();

    public void apply(Entity entity, EntityRenderState state) {
        final SkysensRenderStateExt ext = (SkysensRenderStateExt) state;
        if (!EntityScaleContext.isWorldExtract()) {
            ext.skysens$setModelScale(1f);
            ext.skysens$setNameTagScale(1f);
            ext.skysens$setShape(1f, 1f);
            return;
        }

        final EntityClassifier.Kind kind = EntityClassifier.classify(entity);
        float scale = 1f;
        boolean nameTag = false;
        final boolean living = state instanceof LivingEntityRenderState;
        SHAPE.set(1f, 1f, 1f);
        for (EntityRenderFeature feature : FeatureService.getInstance().getFeatureRegistry().getEntityRenderFeature()) {
            if (!feature.isActive()) {
                continue;
            }
            scale *= feature.getModelScale(entity, kind);
            nameTag |= feature.scaleNameTag(entity, kind);
            if (living) {
                feature.multiplyModelShape(entity, kind, SHAPE);
            }
        }

        ext.skysens$setModelScale(scale);
        // width and depth are applied in the model's frame by LivingEntityRendererMixin, the uniform part here
        ext.skysens$setShape(SHAPE.x, SHAPE.z);
        if (living) {
            ((LivingEntityRenderState) state).scale *= scale;
        }
        ext.skysens$setNameTagScale(nameTag ? scale : 1f);
    }

}
