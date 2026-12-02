package de.vantrex.skysens.client.skyblock.reward;

import de.vantrex.skysens.client.skyblock.drop.DropItemIds;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One line of a {@link RewardBlock}, as the user's logs show them (T028): "Rough Sapphire Gemstone x48" (a gem glyph in
 * front), "Gemstone Powder x122", "Diamond Essence", "Gold Essence x3", "+1,500 ᠅ Mithril Powder", "+69 Copper",
 * "+3 Bits", "+12k Farming XP". Pure.
 */
public sealed interface RewardLine {

    /** An item reward. {@code name} has no count and no glyph. */
    record Item(@NotNull String name, int amount) implements RewardLine {
    }

    /** Powder: {@code type} is {@code MITHRIL}, {@code GEMSTONE} or {@code GLACITE}. Never an item. */
    record Powder(@NotNull String type, long amount) implements RewardLine {
    }

    /** Essence: {@code type} is {@code DIAMOND}, {@code GOLD}, ...; priced by its bazaar id {@code ESSENCE_<TYPE>}. */
    record Essence(@NotNull String type, long amount) implements RewardLine {
        public @NotNull String priceId() {
            return "ESSENCE_" + this.type;
        }
    }

    /** Visitor Copper. */
    record Copper(long amount) implements RewardLine {
    }

    /** Bits. */
    record Bits(long amount) implements RewardLine {
    }

    /** Anything without a value: experience ("+30 Garden Experience", "+12k Farming XP"), perks. */
    record Other(@NotNull String text) implements RewardLine {
    }

    /** "1,500", "12k", "95.7k". */
    String NUMBER = "([\\d,]+(?:\\.\\d+)?[kKmM]?)";
    Pattern POWDER = Pattern.compile("^(?:\\+" + NUMBER + " )?\\W*(Mithril|Gemstone|Glacite) Powder(?: x" + NUMBER + ")?$");
    Pattern ESSENCE = Pattern.compile("^(?:\\+" + NUMBER + " )?(\\w+) Essence(?: x" + NUMBER + ")?$");
    Pattern COPPER = Pattern.compile("^\\+" + NUMBER + " Copper$");
    Pattern BITS = Pattern.compile("^\\+" + NUMBER + " Bits$");
    Pattern OTHER = Pattern.compile("^\\+.*(?:XP|Experience|Exp)$");
    /** Gem glyphs and other symbols Hypixel puts before an item name. */
    Pattern LEADING_SYMBOLS = Pattern.compile("^[^A-Za-z0-9+(\\[]+");
    /** "Name x1,234": the count with a thousands separator, which {@link DropItemIds} doesn't read. */
    Pattern COUNT = Pattern.compile("^(.+?) x([\\d,]+)$");

    /** The meaning of one trimmed reward line. */
    static @NotNull RewardLine parse(@NotNull String line) {
        final String text = LEADING_SYMBOLS.matcher(line.trim()).replaceAll("").trim();
        final Matcher powder = POWDER.matcher(text);
        if (powder.matches()) {
            final String amount = powder.group(1) != null ? powder.group(1) : powder.group(3);
            return new Powder(powder.group(2).toUpperCase(Locale.ROOT), amount == null ? 1 : number(amount));
        }
        final Matcher essence = ESSENCE.matcher(text);
        if (essence.matches()) {
            final String amount = essence.group(1) != null ? essence.group(1) : essence.group(3);
            return new Essence(essence.group(2).toUpperCase(Locale.ROOT), amount == null ? 1 : number(amount));
        }
        final Matcher copper = COPPER.matcher(text);
        if (copper.matches()) {
            return new Copper(number(copper.group(1)));
        }
        final Matcher bits = BITS.matcher(text);
        if (bits.matches()) {
            return new Bits(number(bits.group(1)));
        }
        if (text.isEmpty() || OTHER.matcher(text).matches() || text.startsWith("+")) {
            return new Other(text);
        }
        final Matcher count = COUNT.matcher(text);
        if (count.matches()) {
            return new Item(count.group(1).trim(), (int) Math.min(Integer.MAX_VALUE, number(count.group(2))));
        }
        final DropItemIds.ItemCount item = DropItemIds.parse(text);
        return new Item(item.name(), item.amount());
    }

    /** "1,500" -> 1500, "12k" -> 12000, "95.7k" -> 95700. */
    static long number(@NotNull String text) {
        String digits = text.replace(",", "");
        double factor = 1;
        final char last = Character.toLowerCase(digits.charAt(digits.length() - 1));
        if (last == 'k' || last == 'm') {
            factor = last == 'k' ? 1_000 : 1_000_000;
            digits = digits.substring(0, digits.length() - 1);
        }
        return Math.round(Double.parseDouble(digits) * factor);
    }

}
