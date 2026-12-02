package de.vantrex.skysens.client.platform.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link FogFeature#hideSky}: skips adding the sky render pass, the same early return vanilla takes in lava, powder
 * snow and with blindness. The sky area then keeps the frame's clear colour, which is the fog colour.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkyMixin {

    @Inject(method = "addSkyPass", at = @At("HEAD"), cancellable = true)
    private void skysens$addSkyPass$Head(FrameGraphBuilder frame, CameraRenderState cameraState, GpuBufferSlice fogBuffer,
                                         CallbackInfo ci) {
        for (FogFeature feature : FeatureService.getInstance().getFeatureRegistry().getFogFeature()) {
            if (feature.isActive() && feature.hideSky(cameraState.fogData)) {
                ci.cancel();
                return;
            }
        }
    }

}
