package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.platform.hook.BlockHandlers;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {

    /** The single client-side point where a block the player breaks is removed; HEAD, so the block is still there. */
    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void skysens$onDestroyBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockHandlers.onBlockBreak(pos);
    }

}
