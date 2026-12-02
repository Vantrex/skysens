package de.vantrex.skysens.client.platform.mixin;

import com.mojang.blaze3d.platform.Window;
import de.vantrex.skysens.client.update.DevUpdateService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public abstract class WindowMixin {

    /**
     * The window's close button starts the client shutdown watchdog, which force-exits the game after 15 seconds.
     * When quitting will show the dev build install question instead, skip that callback so the question isn't cut
     * off. The quit itself still goes through {@code Minecraft.stop()} (see {@code MinecraftMixin}).
     * Optional ({@code require = 0}): if the lambda is renamed, the question just has 15 seconds.
     */
    @Inject(method = "lambda$setWindowCloseCallback$0", at = @At("HEAD"), cancellable = true, require = 0)
    private static void skysens$holdCloseForUpdateQuestion(Runnable callback, long window, CallbackInfo ci) {
        if (DevUpdateService.getInstance().wouldAskOnQuit()) {
            ci.cancel();
        }
    }
}
