package de.vantrex.skysens.client.features.visuals.fireveil;

import de.vantrex.skysens.client.skyblock.item.HypixelExtraAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What players hold in their main hand, looked up once per stack because reading the item id copies its data. The wand
 * is recognised by its id, or by its name in case the server leaves the id out for other players' items.
 */
final class HeldItems {

    static final String WAND_ID = "FIRE_VEIL_WAND";
    private static final String WAND_NAME = "fire veil wand";

    private final Map<Player, Held> held = new WeakHashMap<>();

    Held of(Player player) {
        final ItemStack stack = player.getMainHandItem();
        Held current = this.held.get(player);
        if (current == null || current.stack != stack) {
            current = read(stack);
            this.held.put(player, current);
        }
        return current;
    }

    void clear() {
        this.held.clear();
    }

    static Held read(ItemStack stack) {
        if (stack.isEmpty()) {
            return new Held(stack, "", "", false);
        }
        final String id = HypixelExtraAttributes.getExtraAttributes(stack).flatMap(tag -> tag.getString("id")).orElse("");
        final String plain = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        final String name = plain == null ? "" : plain;
        final boolean wand = id.isEmpty() ? name.toLowerCase(Locale.ROOT).contains(WAND_NAME) : id.equals(WAND_ID);
        return new Held(stack, id, name, wand);
    }

    record Held(ItemStack stack, String id, String name, boolean wand) {
    }

}
