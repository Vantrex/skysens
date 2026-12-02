package de.vantrex.skysens.client.features.trading;

import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort offline guess of a Bazaar item's Hypixel id from its chat display name (the same rules as
 * {@code BazaarOrderBook.resolveId}, without the product list): "Wither Essence" to {@code ESSENCE_WITHER},
 * "Triple-Strike V" to {@code ENCHANTMENT_TRIPLE_STRIKE_5}, anything else upper-snake ("Enchanted Diamond" to
 * {@code ENCHANTED_DIAMOND}). Ultimate enchantments (id {@code ENCHANTMENT_ULTIMATE_...}) can't be told apart offline.
 */
public final class TradeItemIds {

    private static final Pattern ENCHANTMENT = Pattern.compile("^(.+) ([IVXLC]+)$");
    private static final Pattern EDGE_SYMBOLS = Pattern.compile("^[^A-Za-z0-9]+|[^A-Za-z0-9]+$");

    private TradeItemIds() {
    }

    /** The cleaned display name: leading and trailing symbols (gemstone icons, stars) removed. */
    public static @NotNull String cleanName(@NotNull String name) {
        return EDGE_SYMBOLS.matcher(name.trim()).replaceAll("").trim();
    }

    public static @NotNull String guessId(@NotNull String name) {
        final String clean = cleanName(name);
        if (clean.endsWith(" Essence")) {
            return "ESSENCE_" + ItemIdUtil.toId(clean.substring(0, clean.length() - " Essence".length()));
        }
        final Matcher enchantment = ENCHANTMENT.matcher(clean);
        if (enchantment.matches() && !clean.startsWith("Enchanted ")) {
            return "ENCHANTMENT_" + ItemIdUtil.toId(enchantment.group(1)) + "_" + ItemIdUtil.romanToInt(enchantment.group(2));
        }
        return ItemIdUtil.toId(clean);
    }
}
