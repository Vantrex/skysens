package de.vantrex.skysens.client.skyblock.diana;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import de.vantrex.skysens.client.skyblock.item.HypixelExtraAttributes;

import java.util.OptionalLong;

/**
 * The Crown of Avarice levels up by taking the coins you dig out of Griffin burrows (SkyHanni's
 * {@code CrownOfAvariceCounter} does the same check). While it is worn and has collected less than
 * {@link #MAX_COINS}, those coins are not purse gain and not profit. Once it holds 1 billion it takes nothing.
 * The crown can be swapped, so the helmet is read at every coin line.
 */
public final class CrownOfAvarice {

    public static final String ID = "CROWN_OF_AVARICE";
    public static final long MAX_COINS = 1_000_000_000L;
    /** The ExtraAttributes key holding the coins collected. */
    private static final String COLLECTED_KEY = "collected_coins";

    private CrownOfAvarice() {
    }

    /**
     * Whether dug-out coins go into the crown. {@code collected} is empty when the crown has no readable counter
     * (treated as not full, like SkyHanni does).
     */
    public static boolean isConsuming(boolean wearingCrown, OptionalLong collected) {
        return wearingCrown && collected.orElse(0L) < MAX_COINS;
    }

    /** Whether the helmet the player wears right now takes the dug-out coins. Client thread. */
    public static boolean isWornAndConsuming() {
        final LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        final ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (helmet.isEmpty()) {
            return false;
        }
        final var attributes = HypixelExtraAttributes.getExtraAttributes(helmet);
        final boolean crown = attributes.flatMap(a -> HypixelExtraAttributes.getString(a, "id")).filter(ID::equals).isPresent();
        if (!crown) {
            return false;
        }
        final OptionalLong collected = attributes.filter(a -> a.contains(COLLECTED_KEY))
                .flatMap(a -> a.getLong(COLLECTED_KEY)).map(OptionalLong::of).orElse(OptionalLong.empty());
        return isConsuming(true, collected);
    }

}
