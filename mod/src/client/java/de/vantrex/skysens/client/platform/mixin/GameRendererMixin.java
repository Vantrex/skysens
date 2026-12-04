package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.features.visuals.preview.WorldViewSnapshot;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    /**
     * T067: after the world is drawn and before the first-person hand pass, let the held item preview copy the view
     * (only while the config screen shows that preview).
     */
    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V"))
    private void skysens$captureWorldView(DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldViewSnapshot.getInstance().capture(((GameRenderer) (Object) this).mainRenderTarget());
    }
}
