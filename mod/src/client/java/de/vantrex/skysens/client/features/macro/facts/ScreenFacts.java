package de.vantrex.skysens.client.features.macro.facts;

import net.minecraft.client.Minecraft;

/** Player state read at the press: sneaking. (Macros never fire with a screen open, so there is no screen to read.) */
public final class ScreenFacts {

    public boolean sneaking() {
        final Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isShiftKeyDown();
    }

}
