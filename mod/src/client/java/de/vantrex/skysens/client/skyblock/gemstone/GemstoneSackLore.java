package de.vantrex.skysens.client.skyblock.gemstone;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads one gem slot of the {@code Gemstones Sack} menu: the item id {@code ROUGH_<GEM>_GEM} and the lore lines
 * {@code Rough: 1,234 (1,234)}, {@code Flawed: 12 (960)}, {@code Fine: 3 (19,200)} (stored amount, then the Rough equivalent
 * in brackets). Pure (no Minecraft).
 */
public final class GemstoneSackLore {

    private static final Pattern ID = Pattern.compile("^ROUGH_([A-Z]+)_GEM$");
    private static final Pattern LINE = Pattern.compile("^(Rough|Flawed|Fine): ([\\d,]+)\\b");

    private GemstoneSackLore() {
    }

    /** What the sack holds of one gemstone, per quality. */
    public record Stock(@NotNull String gem, long rough, long flawed, long fine) {

        public long of(@NotNull GemstoneTier tier) {
            return switch (tier) {
                case ROUGH -> this.rough;
                case FLAWED -> this.flawed;
                case FINE -> this.fine;
                default -> 0;
            };
        }

        public boolean isEmpty() {
            return this.rough == 0 && this.flawed == 0 && this.fine == 0;
        }
    }

    /** The gemstone of a sack slot id ("RUBY" for {@code ROUGH_RUBY_GEM}), null for any other id. */
    public static @Nullable String gem(@Nullable String skyblockId) {
        if (skyblockId == null) {
            return null;
        }
        final Matcher m = ID.matcher(skyblockId);
        return m.matches() ? m.group(1) : null;
    }

    /**
     * The stock of a sack slot from its stripped lore; null if the id is no gemstone or the lore has no quality line
     * (an item in the player's inventory has the same id, but none of these lines).
     */
    public static @Nullable Stock read(@Nullable String skyblockId, @NotNull List<String> strippedLore) {
        final String gem = gem(skyblockId);
        if (gem == null) {
            return null;
        }
        long rough = 0;
        long flawed = 0;
        long fine = 0;
        boolean found = false;
        for (final String line : strippedLore) {
            final Matcher m = LINE.matcher(line.trim());
            if (!m.find()) {
                continue;
            }
            found = true;
            final long amount = amount(m.group(2));
            switch (m.group(1).toLowerCase(Locale.ROOT)) {
                case "rough" -> rough = amount;
                case "flawed" -> flawed = amount;
                default -> fine = amount;
            }
        }
        return found ? new Stock(gem, rough, flawed, fine) : null;
    }

    private static long amount(String text) {
        try {
            return Long.parseLong(text.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

}
