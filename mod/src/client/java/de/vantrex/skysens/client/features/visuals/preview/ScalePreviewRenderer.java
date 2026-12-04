package de.vantrex.skysens.client.features.visuals.preview;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;

/**
 * Draws the own-scale preview (T067/T068): the player model without an entity (like the vanilla skin widget), so it
 * works without a world, with the own per-axis scale, at the player renderer's 15/16 size and with the game's idle
 * arm sway. The base class puts the origin
 * at the bottom centre of the box, one unit = {@link ScalePreviewState#scale()} GUI pixels, y pointing down.
 */
public final class ScalePreviewRenderer extends PictureInPictureRenderer<ScalePreviewState> {

    private static final int FULL_BRIGHT = 0xF000F0;
    /** Feet of the player model, in blocks below the model origin. */
    private static final float FEET = 1.5f;

    private EntityModelSet bakedFrom;
    private Model.Simple wide;
    private Model.Simple slim;

    @Override
    public Class<ScalePreviewState> getRenderStateClass() {
        return ScalePreviewState.class;
    }

    @Override
    protected void renderToTexture(ScalePreviewState state, PoseStack pose, SubmitNodeCollector collector) {
        bakeModels();
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.PLAYER_SKIN);
        pose.pushPose();
        pose.translate(0f, -state.baseline(), 0f);
        pose.mulPose(Axis.YP.rotationDegrees(state.yaw()));
        pose.scale(state.ownX() * ScalePreview.MODEL_SCALE, state.ownY() * ScalePreview.MODEL_SCALE,
                state.ownZ() * ScalePreview.MODEL_SCALE);
        pose.translate(0f, -FEET, 0f);
        Model.Simple model = state.slim() ? slim : wide;
        idlePose(model, state.ageTicks());
        collector.submitModel(model, Unit.INSTANCE, pose, state.skin(), FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, 0, null);
        pose.popPose();
    }

    /**
     * The idle sway of the arms (as the game's {@code AnimationUtils.bobArms}). Set on every frame, since the model
     * is drawn after this method returns; only this renderer uses these model instances.
     */
    private static void idlePose(Model.Simple model, float ageTicks) {
        ModelPart right = model.root().getChild("right_arm");
        ModelPart left = model.root().getChild("left_arm");
        right.resetPose();
        left.resetPose();
        float roll = Mth.cos(ageTicks * 0.09f) * 0.05f + 0.05f;
        float pitch = Mth.sin(ageTicks * 0.067f) * 0.05f;
        right.zRot += roll;
        left.zRot -= roll;
        right.xRot += pitch;
        left.xRot -= pitch;
    }

    /** Bakes the two player models once, again after a resource reload replaced the model set. */
    private void bakeModels() {
        EntityModelSet models = Minecraft.getInstance().getEntityModels();
        if (models != bakedFrom) {
            wide = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER), RenderTypes::entityTranslucent);
            slim = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityTranslucent);
            bakedFrom = models;
        }
    }

    @Override
    protected String getTextureLabel() {
        return "skysens scale preview";
    }
}
