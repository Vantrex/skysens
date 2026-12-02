package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.core.feature.FogCulling;
import de.vantrex.skysens.client.core.feature.FogFeature;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link FogFeature#cullDistance}: no render state (so no drawing) for block entities the fog fully hides. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {

    @Shadow
    private Vec3 cameraPos;

    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private void skysens$cullHidden(BlockEntity blockEntity, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling,
                                    boolean offScreen, CallbackInfoReturnable<BlockEntityRenderState> cir) {
        final BlockPos pos = blockEntity.getBlockPos();
        if (FogCulling.shouldCullBlockEntity(pos.getX(), pos.getY(), pos.getZ(), this.cameraPos)) {
            cir.setReturnValue(null);
        }
    }

}
