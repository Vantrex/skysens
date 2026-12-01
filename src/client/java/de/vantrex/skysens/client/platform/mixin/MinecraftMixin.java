package de.vantrex.skysens.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.vantrex.skysens.client.core.feature.CameraFeature;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.update.DevUpdateService;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;cycle()Lnet/minecraft/client/CameraType;"))
    private CameraType skysens$adjustCycledCamera(CameraType next) {
        for (CameraFeature feature : FeatureService.getInstance().getFeatureRegistry().getCameraFeature()) {
            if (feature.isActive()) {
                next = feature.adjustCycledCamera(next);
            }
        }
        return next;
    }

    /** Quit Game button and the window's close button both end up here; asks once whether to install a dev build. */
    @Inject(method = "stop", at = @At("HEAD"), cancellable = true)
    private void skysens$askToInstallUpdate(CallbackInfo ci) {
        if (DevUpdateService.getInstance().interceptQuit()) {
            ci.cancel();
        }
    }
}
