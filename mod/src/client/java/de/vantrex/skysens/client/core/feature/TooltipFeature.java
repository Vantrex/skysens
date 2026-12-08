package de.vantrex.skysens.client.core.feature;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Adds lines to an item tooltip. Called from {@code platform/hook/TooltipHandlers} (Fabric's {@code ItemTooltipCallback})
 * only while on SkyBlock and when {@link #isActive()}. It runs for every tooltip every frame: keep it to cheap lookups.
 */
public interface TooltipFeature extends Feature {

    /** Appends to {@code lines}, the tooltip lines the game built for {@code stack}. */
    void appendTooltip(ItemStack stack, List<Component> lines);

}
