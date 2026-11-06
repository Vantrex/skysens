package de.vantrex.skysens.client.features.macro.engine;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/** Decides whether a macro may fire right now. */
public final class MacroGate {

    /** BLOCKED: no macro; WORLD: in the world with no screen open, the only state in which macros fire. */
    public enum State { BLOCKED, WORLD }

    private MacroGate() {
    }

    public static boolean isSkyBlockOrBypassed() {
        return SkysensClient.getInstance().isOnSkyBlock()
                || (FabricLoader.getInstance().isDevelopmentEnvironment() && SkysensConfig.getInstance().devCategory.macroIgnoreSkyBlock);
    }

    /**
     * Macros only fire in the world. Any open screen blocks them: containers and inventories (no macro ever acts while
     * a menu is open), chat, the editor, the config and every other screen.
     */
    public static State check() {
        final Minecraft mc = Minecraft.getInstance();
        if (!SkysensConfig.getInstance().macroCategory.enabled || mc.player == null || !isSkyBlockOrBypassed()) {
            return State.BLOCKED;
        }
        return mc.gui.screen() == null ? State.WORLD : State.BLOCKED;
    }

}
