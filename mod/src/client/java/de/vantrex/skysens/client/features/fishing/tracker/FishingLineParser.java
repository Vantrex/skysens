package de.vantrex.skysens.client.features.fishing.tracker;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the fishing chat lines SkySens' fishing tracker counts itself (colour codes already stripped), pure and
 * unit tested with lines from real logs. Treasure items ("GOOD CATCH! You caught a Raw Cod x16!") are not parsed here:
 * they are {@code ChatDropParser}'s ({@code DropSignal.TREASURE}), so they go through the drop pipeline once.
 *
 * <p>Meant for the raw message: a chat stacking mod adds " (2)" to repeated lines afterwards and every raw line is a
 * catch of its own, so repeats are never merged here. A trailing " (2)" is still ignored in case a line comes from a
 * stacked source. Hypixel puts an icon glyph (private use area) and a space in front of the treasure and trophy lines,
 * which is skipped; a line that starts with a letter first ("Party > X: ...", "[502] X: You filleted ...") never matches.
 */
public final class FishingLineParser {

    private static final String DOUBLE_HOOK_PREFIX = "DOUBLE HOOK! ";
    private static final Pattern STACK_COUNTER = Pattern.compile(" \\(\\d+\\)$");
    private static final Pattern LEADING_ICON = Pattern.compile("^[^A-Za-z\\[]+");
    private static final Pattern TROPHY = Pattern.compile(
            "^TROPHY FISH! You caught (?:an? )?(.+) (BRONZE|SILVER|GOLD|DIAMOND)!$");
    private static final Pattern FILLET = Pattern.compile("^You filleted (\\d+) Trophy Fish and received (.+)!$");
    private static final Pattern YIELD = Pattern.compile("^(.+) x(\\d+)$");
    private static final Pattern COINS = Pattern.compile(
            "^(GOOD|GREAT|OUTSTANDING) CATCH! You caught (?:an? )?([\\d,]+) Coins!$");

    private FishingLineParser() {
    }

    /** The meaning of a stripped chat line, empty if it is none of the fishing lines handled here. */
    public static @NotNull Optional<FishingLine> parse(@NotNull String line) {
        String text = STACK_COUNTER.matcher(line.trim()).replaceFirst("");
        text = LEADING_ICON.matcher(text).replaceFirst("");
        if (text.isEmpty()) {
            return Optional.empty();
        }
        final Matcher trophy = TROPHY.matcher(text);
        if (trophy.matches()) {
            return Optional.of(new FishingLine.TrophyFish(trophy.group(1), trophy.group(2)));
        }
        final Matcher coins = COINS.matcher(text);
        if (coins.matches()) {
            return Optional.of(new FishingLine.CoinsTreasure(coins.group(1), Long.parseLong(coins.group(2).replace(",", ""))));
        }
        final Matcher fillet = FILLET.matcher(text);
        if (fillet.matches()) {
            return parseFillet(Integer.parseInt(fillet.group(1)), fillet.group(2));
        }
        final boolean doubleHook = text.startsWith(DOUBLE_HOOK_PREFIX);
        final String creatureText = doubleHook ? text.substring(DOUBLE_HOOK_PREFIX.length()) : text;
        final Optional<String> creature = SeaCreatureMessages.creature(creatureText);
        if (creature.isPresent()) {
            return Optional.of(new FishingLine.SeaCreature(creature.get(), doubleHook));
        }
        return doubleHook ? Optional.of(new FishingLine.UnknownDoubleHook(creatureText)) : Optional.empty();
    }

    /** "Silver Magmafish x5 and Magmafish x316", also "A x1, B x2 and C x3". */
    private static Optional<FishingLine> parseFillet(int fish, String received) {
        final List<FishingLine.Yield> yields = new ArrayList<>();
        for (final String part : received.split(", | and ")) {
            final Matcher yield = YIELD.matcher(part.trim());
            if (!yield.matches()) {
                return Optional.empty();
            }
            yields.add(new FishingLine.Yield(yield.group(1), Integer.parseInt(yield.group(2).replace(",", ""))));
        }
        return Optional.of(new FishingLine.Fillet(fish, List.copyOf(yields)));
    }

}
