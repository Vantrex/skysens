package de.vantrex.skysens.client.features.visuals.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;

/**
 * Sky backdrop of the held item preview without a world (T067): sky, sun and a strip of clouds. Plain 2D GUI
 * drawing. The sun and cloud textures come from the active resource packs through the texture manager, so
 * they follow a pack change (resource reload). In a world the sky gradient and the cloud tint are the level's current
 * sky, fog and cloud colours at the player (time of day, biome); without a world the default day colours.
 * Coordinates are the config screen's virtual units.
 */
final class PreviewScenery {

    /** Default daytime sky (no world): deeper blue at the top, lighter towards the horizon. */
    private static final int SKY_TOP = 0xFF78A7FF;
    private static final int SKY_HORIZON = 0xFFC4DBFF;
    /** The sun: opaque on black, drawn additively like the game's sky does. */
    private static final Identifier SUN = Identifier.withDefaultNamespace("textures/environment/celestial/sun.png");
    private static final int SUN_TEXTURE_SIZE = 32;
    /** Cloud shapes: white where a cloud is, transparent elsewhere (256x256, one texel = one cloud cell). */
    private static final Identifier CLOUDS = Identifier.withDefaultNamespace("textures/environment/clouds.png");
    private static final int CLOUDS_TEXTURE_SIZE = 256;
    private static final int CLOUD_COLUMNS = 48;
    private static final int CLOUD_ROWS = 6;
    /** First texture row of the strip: a band with loose clouds in the vanilla texture. */
    private static final float CLOUD_V = 40f;
    private static final int DEFAULT_CLOUD_COLOUR = 0xCCFFFFFF;
    /** {@code Level.getSkyDarken()} above this counts as night: no sun. */
    private static final int MAX_DAY_DARKEN = 4;

    private PreviewScenery() {
    }

    /** Sky gradient, sun (by day) and a strip of clouds filling the box. */
    static void sky(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        int top = SKY_TOP;
        int horizon = SKY_HORIZON;
        int clouds = DEFAULT_CLOUD_COLOUR;
        boolean day = true;
        if (level != null && mc.player != null) {
            Vec3 eye = mc.player.getEyePosition();
            var attributes = level.environmentAttributes();
            top = 0xFF000000 | attributes.getValue(EnvironmentAttributes.SKY_COLOR, eye);
            horizon = 0xFF000000 | attributes.getValue(EnvironmentAttributes.FOG_COLOR, eye);
            clouds = attributes.getValue(EnvironmentAttributes.CLOUD_COLOR, eye);
            day = level.getSkyDarken() <= MAX_DAY_DARKEN;
        }
        g.fillGradient(x, y, x + width, y + height, top, horizon);
        if (day) {
            int size = Math.max(6, Math.round(width * 0.2f));
            g.blit(RenderPipelines.GUI_NAUSEA_OVERLAY, SUN, x + width - size - Math.round(size * 0.4f),
                    y + Math.round(height * 0.06f), 0f, 0f, size, size, SUN_TEXTURE_SIZE, SUN_TEXTURE_SIZE,
                    SUN_TEXTURE_SIZE, SUN_TEXTURE_SIZE);
        }
        if ((clouds >>> 24) != 0) {
            float texel = width / (float) CLOUD_COLUMNS;
            g.blit(RenderPipelines.GUI_TEXTURED, CLOUDS, x, y + Math.round(height * 0.12f), 0f, CLOUD_V, width,
                    Math.max(1, Math.round(CLOUD_ROWS * texel)), CLOUD_COLUMNS, CLOUD_ROWS, CLOUDS_TEXTURE_SIZE,
                    CLOUDS_TEXTURE_SIZE, clouds);
        }
    }

}
