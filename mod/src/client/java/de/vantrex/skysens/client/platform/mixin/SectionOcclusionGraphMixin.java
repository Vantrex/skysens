package de.vantrex.skysens.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.vantrex.skysens.client.core.feature.FogCulling;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@link FogFeature#cullDistance}: the terrain graph only visits sections within the view distance (in chunks) of the
 * camera section. This shrinks that distance to what the fog leaves visible, so hidden sections are not even
 * traversed or drawn. The graph is cached: the feature invalidates it when the radius changes.
 */
@Mixin(SectionOcclusionGraph.class)
public abstract class SectionOcclusionGraphMixin {

    @ModifyExpressionValue(method = "isInViewDistance", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ViewArea;getViewDistance()I"))
    private int skysens$limitViewDistance(int viewDistance) {
        return FogCulling.terrainViewDistance(viewDistance);
    }

}
