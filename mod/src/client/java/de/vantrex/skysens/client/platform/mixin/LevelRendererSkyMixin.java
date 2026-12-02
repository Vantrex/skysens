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
 * {@link FogFeature#hideSky}: skips adding the sky render pass, like vanilla does in lava, powder snow and with
 * blindness. The sky area then keeps the frame's clear colour, which is the fog colour.
 * <p>
 * Injected right before the pass is added, not at HEAD: {@code addSkyPass} first rebuilds the {@code SkyRenderer}
 * when a resource reload asked for it, and that request only lasts one frame. Returning before it would leave the
 * sky with the sun and moon quads of the old atlas once the sky is shown again.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkyMixin {

    @Inject(method = "addSkyPass", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;addPass(Ljava/lang/String;)Lcom/mojang/blaze3d/framegraph/FramePass;"))
    private void skysens$addSkyPass$BeforeAddPass(FrameGraphBuilder frame, CameraRenderState cameraState, GpuBufferSlice fogBuffer,
                                         CallbackInfo ci) {
        for (FogFeature feature : FeatureService.getInstance().getFeatureRegistry().getFogFeature()) {
            if (feature.isActive() && feature.hideSky(cameraState.fogData)) {
                ci.cancel();
                return;
            }
        }
    }

}
