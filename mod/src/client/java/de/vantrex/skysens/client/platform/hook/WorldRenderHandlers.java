package de.vantrex.skysens.client.platform.hook;

import de.vantrex.skysens.client.core.feature.FeatureRegistry;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.WorldRenderFeature;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** In-world drawing of the features. */
public class WorldRenderHandlers {

    private static final FeatureRegistry FEATURE_REGISTRY = FeatureService.getInstance().getFeatureRegistry();

    public static void register() {
        LevelRenderEvents.COLLECT_SUBMITS.register(WorldRenderHandlers::collectSubmits);
    }

    private static void collectSubmits(LevelRenderContext context) {
        for (final WorldRenderFeature feature : FEATURE_REGISTRY.getWorldRenderFeature()) {
            if (feature.isActive()) {
                feature.renderWorld(context);
            }
        }
    }

}
