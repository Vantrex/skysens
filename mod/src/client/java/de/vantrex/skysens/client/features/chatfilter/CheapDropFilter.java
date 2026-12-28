package de.vantrex.skysens.client.features.chatfilter;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.chatfilter.config.ChatFilterCategory;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.ChatDropParser;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.zone.TheEndZoneEnum;
import de.vantrex.skysens.client.skyblock.diana.DianaTracker;
import de.vantrex.skysens.client.skyblock.slayer.SlayerTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Takes cheap drop lines ("RARE DROP! ...", "PET DROP! ...") out of the chat and hands them to
 * {@link CheapDropFeedFeature} (drop feed HUD and chat summary). Boss drops stay
 * in the chat: slayer (boss up or just killed), dungeon and Kuudra runs, the Dragon's Nest in the End and Diana's
 * mythological mobs. So do drops whose price is unknown and drops at or over the limit.
 * <p>
 * Only the chat line is cancelled; the drop pipeline reads the raw packet before that, so trackers, loot share and
 * BI see the drop as usual. Party and co-op chat lines that quote a drop are no drops for {@link ChatDropParser}.
 */
final class CheapDropFilter {

    private CheapDropFilter() {
    }

    /** Records the drop and returns true if it is a cheap non-boss drop to take out of the chat. */
    static boolean collect(Component message) {
        final ChatFilterCategory config = SkysensConfig.getInstance().chatFilterCategory;
        // with neither of the two on, the drop would disappear, so it stays in chat
        if (!config.cheapDropsToActionBar || !config.dropFeed && !config.dropSummary) {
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
        final ChatDrop found = drop.get();
        final CheapDropFeedFeature feed = CheapDropFeedFeature.getInstance();
        final Component name = DropItemName.of(message, found.name());
        if (found.signal() == DropSignal.PRISTINE || found.signal() == DropSignal.COMPACT) {
            feed.addProc(DropItemName.of(message, found.prefix()), found.id(), name, found.amount(), value.getAsDouble());
        } else if (found.signal() == DropSignal.PEST) {
            // pest loot has no rarity in its message
            feed.add(found.id(), null, null, name, found.amount(), value.getAsDouble());
        } else {
            feed.add(found.id(), found.prefix(), DropItemName.of(message, found.prefix()), name, found.amount(),
                    value.getAsDouble());
        }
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
