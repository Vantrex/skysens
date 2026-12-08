package de.vantrex.skysens.client.platform.hook;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.feature.FeatureRegistry;
import de.vantrex.skysens.client.core.feature.FeatureService;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

public class TooltipHandlers {

    private static final FeatureRegistry FEATURE_REGISTRY = FeatureService.getInstance().getFeatureRegistry();

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (FEATURE_REGISTRY.getTooltipFeature().isEmpty() || !SkysensClient.getInstance().isOnSkyBlock()) {
                return;
            }
            for (final var tooltipFeature : FEATURE_REGISTRY.getTooltipFeature()) {
                if (tooltipFeature.isActive()) {
                    tooltipFeature.appendTooltip(stack, lines);
                }
            }
        });
    }

}
