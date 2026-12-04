package de.vantrex.skysens.client.features.visuals.preview;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * A copy of the current world view without the first-person hand (T067), the backdrop of the held item preview. Each
 * frame while the preview asks for it, {@code GameRendererMixin} calls {@link #capture} after the world is drawn and
 * before the hand pass; the GUI (and the config screen's dim backdrop) is drawn later, so the copy is the clean view.
 * The copy is a GPU-side texture copy, no read-back; nothing is copied while no preview is shown.
 */
public final class WorldViewSnapshot {

    @Getter
    private static final WorldViewSnapshot instance = new WorldViewSnapshot();

    /** Texture id the GUI blits the copy with. */
    public static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath("skysens", "preview/world_view");
    /** The preview counts as shown for this long after it last asked; also how old a copy may be. */
    private static final long FRESH_MS = 500;

    private final SnapshotTexture texture = new SnapshotTexture();
    private boolean registered;
    private long requestedAt = -FRESH_MS;
    private long capturedAt = -FRESH_MS;

    private WorldViewSnapshot() {
    }

    /** Called by the preview every frame it is drawn, so the next frames capture the view. */
    public void request() {
        requestedAt = Util.getMillis();
    }

    /** Whether a recent copy of the world view exists (false without a world). */
    public boolean isAvailable() {
        return Minecraft.getInstance().level != null && Util.getMillis() - capturedAt < FRESH_MS
                && texture.getTexture() != null;
    }

    public int width() {
        return texture.getTexture() == null ? 1 : texture.getTexture().getWidth(0);
    }

    public int height() {
        return texture.getTexture() == null ? 1 : texture.getTexture().getHeight(0);
    }

    /** Copies the main render target's colour into the snapshot texture, if a preview asked for it recently. */
    public void capture(RenderTarget main) {
        long now = Util.getMillis();
        if (now - requestedAt >= FRESH_MS || Minecraft.getInstance().level == null) {
            return;
        }
        GpuTexture source = main.getColorTexture();
        if (source == null || (source.usage() & GpuTexture.USAGE_COPY_SRC) == 0) {
            return;
        }
        int w = source.getWidth(0);
        int h = source.getHeight(0);
        texture.ensure(w, h, source);
        if (!registered) {
            Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
            registered = true;
        }
        RenderSystem.getDevice().createCommandEncoder()
                .copyTextureToTexture(source, texture.getTexture(), 0, 0, 0, 0, 0, w, h);
        capturedAt = now;
    }

    /** A texture whose GPU texture is (re)created here to the size of the view. */
    private static final class SnapshotTexture extends AbstractTexture {

        void ensure(int w, int h, GpuTexture like) {
            if (texture != null && texture.getWidth(0) == w && texture.getHeight(0) == h
                    && texture.getFormat() == like.getFormat()) {
                return;
            }
            releaseTextures();
            var device = RenderSystem.getDevice();
            texture = device.createTexture(() -> "SkySens preview world view",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, like.getFormat(), w, h, 1, 1);
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
