package de.vantrex.skysens.client.features.macro.action;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.util.ClientUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** The red "blocked / waiting" hint for macros (*Show Blocked Hint*). */
public final class MacroHints {

    private MacroHints() {
    }

    public static void show(String text) {
        if (!SkysensConfig.getInstance().macroCategory.showBlockedHint) {
            return;
        }
        final Component message = Component.literal(text).withStyle(ChatFormatting.RED);
        if (SkysensClient.getInstance().isOnSkyBlock()) {
            // about the key just pressed, so it doesn't wait behind other messages
            ClientUtil.sendSecondaryActionBar(message, 1500, true);
        } else {
            // Only reachable with the dev bypass: the secondary action bar is only drawn on SkyBlock.
            ClientUtil.sendActionBar(message);
        }
    }

}
