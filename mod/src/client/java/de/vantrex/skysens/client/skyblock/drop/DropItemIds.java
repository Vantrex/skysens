package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the item names of drop messages and sack summaries into Hypixel item ids and counts. The one normalisation
 * for both sides, so a chat drop and its sack entry get the same id ("Lavatears Rune I" -> {@code LAVATEARS_RUNE;1}
 * from "VERY RARE DROP! (◆ Lavatears Rune I)" and from "+1 Lavatears Rune I (Rune Sack)"). Pure.
 */
public final class DropItemIds {

    /** "2x Item", "Item x2". */
    static final Pattern ITEM_PATTERN = Pattern.compile("^(?:(\\d{1,5})x )?(.+?)(?: x(\\d{1,5}))?$");
    static final Pattern BOOK_PATTERN = Pattern.compile("^Enchanted Book \\((.+) ([IVXLC]+)\\)$");
    /** "Fire Aspect III", an enchanted book named by its enchant only. */
    static final Pattern ENCHANT_PATTERN = Pattern.compile("^(.+) ([IVXLC]+)$");
    static final Pattern RUNE_PATTERN = Pattern.compile("^(.+) Rune ([IVXLC]+)$");

    /** An item id and how many of it. */
    public record ItemCount(@NotNull String id, @NotNull String name, int amount) {
    }

    private DropItemIds() {
    }

    /**
     * The Hypixel item id, the name without the count and the count of a drop, e.g. "Enchanted Book (Smoldering I)" ->
     * {@code ENCHANTMENT_SMOLDERING_1} x1, "48x Enchanted Melon Slice" -> {@code ENCHANTED_MELON_SLICE} x48.
     */
    public static @NotNull ItemCount parse(@NotNull String item) {
        final String trimmed = item.trim();
        final Matcher book = BOOK_PATTERN.matcher(trimmed);
        if (book.matches()) {
            return new ItemCount("ENCHANTMENT_" + ItemIdUtil.toId(book.group(1)) + "_" + ItemIdUtil.romanToInt(book.group(2)),
                    trimmed, 1);
        }
        final Matcher matcher = ITEM_PATTERN.matcher(trimmed);
        final String name = matcher.matches() ? matcher.group(2) : trimmed;
        final String amount = !matcher.matches() ? null : matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
        return new ItemCount(id(name), name, amount != null ? Integer.parseInt(amount) : 1);
    }

    /** The Hypixel item id of a name without a count, e.g. "Lavatears Rune I" -> {@code LAVATEARS_RUNE;1}. */
    public static @NotNull String id(@NotNull String name) {
        final String trimmed = name.trim();
        final Matcher book = BOOK_PATTERN.matcher(trimmed);
        if (book.matches()) {
            return "ENCHANTMENT_" + ItemIdUtil.toId(book.group(1)) + "_" + ItemIdUtil.romanToInt(book.group(2));
        }
        final Matcher rune = RUNE_PATTERN.matcher(trimmed);
        if (rune.matches()) {
            return ItemIdUtil.toId(rune.group(1)) + "_RUNE;" + ItemIdUtil.romanToInt(rune.group(2));
        }
        return ItemIdUtil.toId(trimmed);
    }

}
