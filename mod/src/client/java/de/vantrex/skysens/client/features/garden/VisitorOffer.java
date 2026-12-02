package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The items a Garden visitor wants, read from the lore of the "Accept Offer" button (slot 29) of the visitor's menu
 * (T028). Format from SkyHanni's {@code VisitorTooltipParser} and Skyblocker's {@code VisitorHelper}, not captured in
 * the user's logs yet:
 * <pre>
 * Items Required:
 *  Enchanted Hay Bale x5
 *  Wheat x64
 *
 * Rewards:
 *  ...
 * </pre>
 * Pure.
 */
public record VisitorOffer(@NotNull List<RewardLine.Item> required) {

    private static final String REQUIRED = "Items Required:";
    private static final String REWARDS = "Rewards:";

    /** The offer of the button's lore (colour codes stripped), null if it has no "Items Required:" section. */
    public static @Nullable VisitorOffer parse(@NotNull List<String> lore) {
        final List<RewardLine.Item> required = new ArrayList<>();
        boolean inRequired = false;
        boolean seen = false;
        for (final String raw : lore) {
            final String line = raw.trim();
            if (line.startsWith(REQUIRED)) {
                inRequired = true;
                seen = true;
                continue;
            }
            if (!inRequired) {
                continue;
            }
            if (line.isEmpty() || line.startsWith(REWARDS)) {
                break;
            }
            if (RewardLine.parse(line) instanceof RewardLine.Item item) {
                required.add(item);
            }
        }
        return seen ? new VisitorOffer(List.copyOf(required)) : null;
    }

}
