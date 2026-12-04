package de.vantrex.skysens.client.features.visuals.preview;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.HeldItemRenderFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Draws the first-person held item into the preview box (T067), the way the game draws it in the hand:
 * <ol>
 *     <li>a perspective projection like the game's hand pass (near 0.05, far 100, 70 degrees), with the box's aspect
 *     (the preview box has the window's aspect, so the box is a small copy of the screen),</li>
 *     <li>vanilla's item arm position ({@code ItemInHandRenderer.applyItemArmTransform} at rest: x ±0.56, y -0.52,
 *     z -0.72; the swing and equip parts are zero at rest),</li>
 *     <li>every active {@link HeldItemRenderFeature}, exactly as {@code ItemInHandRendererMixin} applies them,</li>
 *     <li>the item model in the first-person display context of that hand.</li>
 * </ol>
 * The base class sets an orthographic projection for the box; the perspective set here replaces it for this
 * texture only and the previous projection is put back after the pass.
 */
public final class HeldItemPreviewRenderer extends PictureInPictureRenderer<HeldItemPreviewState> {

    /** Field of view of the game's hand pass ({@code CameraRenderState.hudFov}), not the FOV option. */
    private static final float HAND_FOV = 70f;
    private static final float NEAR = 0.05f;
    private static final float FAR = 100f;
    /** Full block and sky light: the preview shows the item as in daylight. */
    private static final int FULL_BRIGHT = 0xF000F0;

    private final Projection projection = new Projection();
    private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("SkySens held item preview");
    private final ItemStackRenderState itemState = new ItemStackRenderState();

    @Override
    public Class<HeldItemPreviewState> getRenderStateClass() {
        return HeldItemPreviewState.class;
    }

    @Override
    public void prepare(HeldItemPreviewState state, GuiRenderState guiState, FeatureRenderDispatcher dispatcher,
                        int guiScale) {
        GpuBufferSlice previousProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType previousType = RenderSystem.getProjectionType();
        try {
            super.prepare(state, guiState, dispatcher, guiScale);
        } finally {
            if (previousProjection != null) {
                RenderSystem.setProjectionMatrix(previousProjection, previousType);
            }
        }
    }

    @Override
    protected void renderToTexture(HeldItemPreviewState state, PoseStack ignoredGuiPose, SubmitNodeCollector collector) {
        Minecraft mc = Minecraft.getInstance();
        projection.setupPerspective(NEAR, FAR, HAND_FOV, state.x1() - state.x0(), state.y1() - state.y0());
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
        mc.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);

        HumanoidArm arm = state.arm();
        PoseStack pose = new PoseStack();
        pose.translate(arm == HumanoidArm.RIGHT ? 0.56f : -0.56f, -0.52f, -0.72f);
        for (HeldItemRenderFeature feature : FeatureService.getInstance().getFeatureRegistry().getHeldItemRenderFeature()) {
            if (feature.isActive()) {
                feature.transformHeldItem(pose, arm);
            }
        }
        ItemDisplayContext context = arm == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        // level and owner may be null (title screen); they only feed item model properties such as a compass
        mc.getItemModelResolver().updateForTopItem(itemState, state.stack(), context, mc.level, mc.player, 0);
        itemState.submit(pose, collector, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
    }

    @Override
    protected String getTextureLabel() {
        return "skysens held item preview";
    }

    @Override
    public void close() {
        super.close();
        projectionBuffer.close();
    }
}
