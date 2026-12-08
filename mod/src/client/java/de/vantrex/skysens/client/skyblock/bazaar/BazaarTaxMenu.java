package de.vantrex.skysens.client.skyblock.bazaar;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the player's bazaar tax rate from the {@code Community Shop} menu: the Account Upgrade item named
 * {@code Bazaar Flipper <next tier>} has the lore line {@code Your Tax Rate: 1.125%} (seen in a dump on 2026-12-08, next to
 * {@code Your Limit: 14 + 7 orders} and {@code Each tier: +7 orders & -0.125% tax}). The item name changes with the tier, so
 * it is matched by its prefix, the rate by its line. Pure (no Minecraft).
 */
public final class BazaarTaxMenu {

    public static final String TITLE = "Community Shop";
    /** The tax without Bazaar Flipper, in percent: 1.25%, minus 0.125% per level, down to 1% at level 2. */
    public static final double BASE_PERCENT = 1.25;

    private static final String ITEM_PREFIX = "Bazaar Flipper";
    private static final Pattern RATE = Pattern.compile("^Your Tax Rate: (\\d+(?:\\.\\d+)?)%");

    private BazaarTaxMenu() {
    }

    /** One slot of the menu: hover name and lore lines, formatting codes stripped. */
    public record Slot(@NotNull String name, @NotNull List<String> lore) {
    }

    /** The tax rate in percent that one of the slots shows, empty if none does. */
    public static @NotNull OptionalDouble read(@Nullable String title, @NotNull List<Slot> slots) {
        if (!TITLE.equals(title)) {
            return OptionalDouble.empty();
        }
        for (final Slot slot : slots) {
            if (!slot.name().startsWith(ITEM_PREFIX)) {
                continue;
            }
            for (final String line : slot.lore()) {
                final Matcher m = RATE.matcher(line.trim());
                if (m.find()) {
                    return OptionalDouble.of(Double.parseDouble(m.group(1)));
                }
            }
        }
        return OptionalDouble.empty();
    }

}
