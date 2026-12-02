package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@link FogFeature#fogComputed}: tells every fog feature, active or not, that the frame's fog is final, so it can
 * tell whether the frame's atmospheric fog was one of its own (the same {@link FogData} object) and reset its state.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void skysens$setupFog$Return(Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkenWorldAmount,
                                         ClientLevel level, CallbackInfoReturnable<FogData> cir) {
        final FogData data = cir.getReturnValue();
        for (FogFeature feature : FeatureService.getInstance().getFeatureRegistry().getFogFeature()) {
            feature.fogComputed(data);
        }
    }

}
