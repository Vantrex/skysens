package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link FogFeature}: adjusts the normal (atmospheric) fog after vanilla computed it for the frame.
 * FogRenderer only calls this environment when no water, lava, powder snow, blindness or darkness fog applies, so
 * those stay vanilla. Only the per-frame {@link FogData} is changed, which goes into the fog uniform buffer.
 */
@Mixin(AtmosphericFogEnvironment.class)
public abstract class AtmosphericFogEnvironmentMixin {

    @Inject(method = "setupFog", at = @At("TAIL"))
    private void skysens$setupFog$Tail(FogData data, Camera camera, ClientLevel level, float renderDistance,
                                       DeltaTracker deltaTracker, CallbackInfo ci) {
        for (FogFeature feature : FeatureService.getInstance().getFeatureRegistry().getFogFeature()) {
            if (feature.isActive()) {
                feature.atmosphericFog$Tail(data, level, camera, level.getRainLevel(deltaTracker.getGameTimeDeltaPartialTick(false)));
            }
        }
    }

}
