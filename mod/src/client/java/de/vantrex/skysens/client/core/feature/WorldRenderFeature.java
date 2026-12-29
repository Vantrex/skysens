package de.vantrex.skysens.client.core.feature;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;

/**
 * Draws in the world. Called once per frame while the level collects what to draw, also off SkyBlock. Submit geometry
 * to {@code context.submitNodeCollector()}; coordinates are relative to the camera.
 */
public interface WorldRenderFeature extends Feature {

    void renderWorld(LevelRenderContext context);

}
