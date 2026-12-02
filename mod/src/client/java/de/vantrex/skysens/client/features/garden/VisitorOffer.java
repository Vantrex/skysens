package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The items a Garden visitor wants, read from the lore of the "Accept Offer" button (slot 29) of the visitor's menu
 * (T028). Format captured by the user (2026-12), matching SkyHanni's {@code VisitorTooltipParser}; lines added by other
 * mods (starting with "-") are skipped:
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
    /** "Enchanted Sunflower x246", with a suffix another mod may add after the count dropped. */
    private static final Pattern REQUIRED_COUNT = Pattern.compile("^(.+? x[\\d,]+) \\(.*\\)$");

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
            // other mods add lines such as SkyHanni's "- 39.360x Sunflower (in 1m 5s)": skip them
            if (line.startsWith("-")) {
                continue;
            }
            final Matcher count = REQUIRED_COUNT.matcher(line);
            final RewardLine reward = RewardLine.parse(count.matches() ? count.group(1) : line);
            if (reward instanceof RewardLine.Item item) {
                required.add(item);
            }
        }
        return seen ? new VisitorOffer(List.copyOf(required)) : null;
    }

}
