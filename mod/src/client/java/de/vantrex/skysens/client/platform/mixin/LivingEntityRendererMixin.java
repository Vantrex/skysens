package de.vantrex.skysens.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.FeatureService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    /**
     * Vanilla's name tag check contains {@code entity != camera entity}. For the local player that is always false,
     * so the own name tag never shows. Returning no camera entity for the local player lifts that restriction; the
     * remaining checks (F1, invisibility, sneaking distance, riding) stay vanilla.
     */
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
