package de.vantrex.skysens.client.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.vantrex.skysens.client.features.visuals.render.InventoryPreviewScale;
import de.vantrex.skysens.client.features.visuals.render.SkysensRenderStateExt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin {

    /**
     * T066: the own scale in the inventory player preview (also used by the creative inventory). Vanilla resets the
     * state's scale to 1 here, so the uniform part goes through the pixels-per-block argument and the width/depth
     * through the render state's shape; {@link InventoryPreviewScale} shrinks all of it to fit the box.
     */
    @WrapOperation(method = "extractEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIIFFFLnet/minecraft/world/entity/LivingEntity;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;entity(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FLorg/joml/Vector3fc;Lorg/joml/Quaternionfc;Lorg/joml/Quaternionfc;IIII)V"))
    private static void skysens$scaleOwnPreview(GuiGraphicsExtractor graphics, EntityRenderState state, float scale,
                                                Vector3fc translation, Quaternionfc rotation, Quaternionfc overrideCameraAngle,
                                                int x0, int y0, int x1, int y1, Operation<Void> original,
                                                @Local(argsOnly = true) LivingEntity entity) {
        if (entity == Minecraft.getInstance().player) {
            final InventoryPreviewScale.Result result = InventoryPreviewScale.compute(x1 - x0, y1 - y0, scale);
            if (result != null) {
                ((SkysensRenderStateExt) state).skysens$setShape(result.shapeX(), result.shapeZ());
                original.call(graphics, state, result.scale(), translation, rotation, overrideCameraAngle, x0, y0, x1, y1);
                return;
            }
        }
        original.call(graphics, state, scale, translation, rotation, overrideCameraAngle, x0, y0, x1, y1);
    }
}
