package de.vantrex.skysens.client.platform.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link FogFeature#hideSky}: skips adding the sky render pass, like vanilla does in lava, powder snow and with
 * blindness. The sky area then keeps the frame's clear colour, which is the fog colour.
 * <p>
 * The pass is skipped at HEAD, and this mixin has a low priority value so its handler runs before those of other
 * mods. Sky mods (e.g. Skyboxify) queue their draws for the frame at HEAD of {@code addSkyPass} and only draw and
 * clear that queue inside the pass: cancelling after them would let the queue grow every frame the sky is hidden and
 * freeze the game when the sky is shown again.
 * <p>
 * One case can't return at HEAD: {@code addSkyPass} first rebuilds the {@code SkyRenderer} when a resource reload
 * asked for it (or none exists yet), and that request only lasts one frame. Returning before it would leave the sky
 * with the sun and moon quads of the old atlas once the sky is shown again. Those frames run on and are cancelled
 * right before the pass is added instead.
 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererSkyMixin {

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Shadow
    private SkyRenderer skyRenderer;

    @Inject(method = "addSkyPass", cancellable = true, at = @At("HEAD"))
    private void skysens$addSkyPass$Head(FrameGraphBuilder frame, CameraRenderState cameraState, GpuBufferSlice fogBuffer,
                                         CallbackInfo ci) {
        if (this.levelRenderState.shouldResetSkyRenderer || this.skyRenderer == null) {
            return;
        }
        this.skysens$cancelIfSkyHidden(cameraState, ci);
    }

    @Inject(method = "addSkyPass", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;addPass(Ljava/lang/String;)Lcom/mojang/blaze3d/framegraph/FramePass;"))
    private void skysens$addSkyPass$BeforeAddPass(FrameGraphBuilder frame, CameraRenderState cameraState, GpuBufferSlice fogBuffer,
                                                  CallbackInfo ci) {
        this.skysens$cancelIfSkyHidden(cameraState, ci);
    }

    @Unique
    private void skysens$cancelIfSkyHidden(CameraRenderState cameraState, CallbackInfo ci) {
        for (FogFeature feature : FeatureService.getInstance().getFeatureRegistry().getFogFeature()) {
            if (feature.isActive() && feature.hideSky(cameraState.fogData)) {
                ci.cancel();
                return;
            }
        }
    }

}
