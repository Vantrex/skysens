package de.vantrex.skysens.client.platform.hook;

import com.mojang.blaze3d.platform.InputConstants;
import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.ui.WarpToMenuScreen;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.Feature;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.features.visuals.config.FogAccordion;
import de.vantrex.skysens.client.util.ClientUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** Key mappings, set in Controls under "SkySens". All unbound by default. */
public class KeyHandlers {

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("skysens", "main"));

    public static void register() {
        final KeyMapping warpToMenu = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skysens.warpto_menu",
                InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));
        final KeyMapping toggleFog = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skysens.toggle_fog",
                InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (warpToMenu.consumeClick()) {
                if (SkysensClient.getInstance().isOnSkyBlock() && SkysensConfig.getInstance().chatCommandsCategory.warpToMenu) {
                    WarpToMenuScreen.open();
                }
            }
            while (toggleFog.consumeClick()) {
                final FogAccordion fog = SkysensConfig.getInstance().visualsCategory.fog;
                fog.enabled = !fog.enabled;
                SkysensConfig.getInstance().saveNow();
                final MutableComponent message = Component.literal("Custom fog ").append(fog.enabled
                        ? Component.literal("on").withStyle(ChatFormatting.GREEN)
                        : Component.literal("off").withStyle(ChatFormatting.RED));
                // On, but the "Where" or "Islands" setting keeps it from drawing here.
                if (fog.enabled && FeatureService.getInstance().getFeatureRegistry().getFogFeature().stream()
                        .noneMatch(Feature::isActive)) {
                    message.append(Component.literal(" (not shown here)").withStyle(ChatFormatting.GRAY));
                }
                ClientUtil.sendActionBar(message);
            }
        });
    }

}
