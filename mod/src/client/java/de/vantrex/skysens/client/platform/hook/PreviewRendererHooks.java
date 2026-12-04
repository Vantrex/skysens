package de.vantrex.skysens.client.platform.hook;

import de.vantrex.skysens.client.features.visuals.preview.HeldItemPreviewRenderer;
import de.vantrex.skysens.client.features.visuals.preview.ScalePreviewRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;

/**
 * Registers the picture-in-picture renderers of the config screen previews (T067) with Fabric's
 * {@link PictureInPictureRendererRegistry}. A preview submits its render state with
 * {@code GuiGraphicsExtractor.guiRenderState.addPicturesInPictureState}; the GUI renderer draws it into its own texture.
 */
public final class PreviewRendererHooks {

    private PreviewRendererHooks() {
    }

    public static void register() {
        PictureInPictureRendererRegistry.register(context -> new HeldItemPreviewRenderer());
        PictureInPictureRendererRegistry.register(context -> new ScalePreviewRenderer());
    }
}
