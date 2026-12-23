package de.vantrex.skysens.client.features.chatfilter;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.chatfilter.config.ChatFilterCategory;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.ChatDropParser;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.zone.TheEndZoneEnum;
import de.vantrex.skysens.client.skyblock.diana.DianaTracker;
import de.vantrex.skysens.client.skyblock.slayer.SlayerTracker;
import de.vantrex.skysens.client.util.ClientUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Moves cheap drop lines ("RARE DROP! ...", "PET DROP! ...") from the chat to the second action bar. Boss drops stay
 * in the chat: slayer (boss up or just killed), dungeon and Kuudra runs, the Dragon's Nest in the End and Diana's
 * mythological mobs. So do drops whose price is unknown and drops at or over the limit.
 * <p>
 * Only the chat line is cancelled; the drop pipeline reads the raw packet before that, so trackers, loot share and
 * BI see the drop as usual. Party and co-op chat lines that quote a drop are no drops for {@link ChatDropParser}.
 */
final class CheapDropFilter {

    private static final long DURATION_MS = 6_000;

    private CheapDropFilter() {
    }

    /** Shows the line in the second action bar and returns true if it is a cheap non-boss drop to take out of the chat. */
    static boolean moveToActionBar(Component message) {
        final ChatFilterCategory config = SkysensConfig.getInstance().chatFilterCategory;
        if (!config.cheapDropsToActionBar) {
            return false;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        final Optional<ChatDrop> drop = text == null ? Optional.empty() : ChatDropParser.parse(text);
        if (drop.isEmpty() || isBossContext()) {
            return false;
        }
        final OptionalDouble value = DropValues.value(drop.get().item());
        if (!isCheap(value, config.cheapDropLimitThousands * 1000.0)) {
            return false;
        }
        ClientUtil.sendSecondaryActionBar(message, DURATION_MS);
        return true;
    }

    /** Cheap means a known price under the limit; an unknown price is never cheap. */
    static boolean isCheap(OptionalDouble value, double limitCoins) {
        return value.isPresent() && value.getAsDouble() < limitCoins;
    }

    /** Whether the player is where the drops are boss drops. */
    private static boolean isBossContext() {
        final LocationService locations = LocationService.getInstance();
        return SlayerTracker.getInstance().isBossFightOrJustEnded()
                || locations.isInInstance()
                || DianaTracker.getInstance().isDoingDiana()
                || locations.getCurrentZone() != null && locations.getCurrentZone().getZoneEnum() == TheEndZoneEnum.DRAGONS_NEST;
    }

}
