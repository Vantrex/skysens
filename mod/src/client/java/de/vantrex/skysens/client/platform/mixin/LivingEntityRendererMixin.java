package de.vantrex.skysens.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.FeatureService;
import net.minecraft.client.Minecraft;
import de.vantrex.skysens.client.features.visuals.render.SkysensRenderStateExt;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    /**
     * Vanilla's name tag check contains {@code entity != camera entity}. For the local player that is always false,
     * so the own name tag never shows. Returning no camera entity for the local player lifts that restriction; the
     * remaining checks (F1, invisibility, sneaking distance, riding) stay vanilla.
     */
    /**
     * Non-uniform model shape (T058): width and depth on top of the uniform {@code state.scale}. Applied right before
     * the renderer's own {@code scale(state, pose)}, i.e. after the body rotation (so the shape turns with the body)
     * and before the model is moved down to the feet (so the feet stay on the ground).
     */
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void skysens$applyShape(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                                    CameraRenderState camera, CallbackInfo ci) {
        final SkysensRenderStateExt ext = (SkysensRenderStateExt) state;
        final float x = ext.skysens$getShapeX();
        final float z = ext.skysens$getShapeZ();
        if (x != 1f || z != 1f) {
            poseStack.scale(x, 1f, z);
        }
    }

    @ModifyExpressionValue(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;getCameraEntity()Lnet/minecraft/world/entity/Entity;"))
    private Entity skysens$ownNameTag(Entity camera, LivingEntity entity, double distanceSq) {
        if (camera != null && camera == entity && entity == Minecraft.getInstance().player) {
            for (EntityRenderFeature feature : FeatureService.getInstance().getFeatureRegistry().getEntityRenderFeature()) {
                if (feature.isActive() && feature.showOwnNameTag()) {
                    return null;
                }
            }
        }
        return camera;
    }
}
