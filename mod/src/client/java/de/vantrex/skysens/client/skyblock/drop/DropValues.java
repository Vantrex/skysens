package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.util.ClientUtil;
import org.jetbrains.annotations.NotNull;

import java.util.OptionalDouble;
import java.util.regex.Matcher;

/** Prices drops: enchanted books and runes by id from SkySens' own data, everything else by display name. */
public final class DropValues {

    private DropValues() {
    }

    /**
     * Total value of a drop (price times amount), empty if the price is unknown. Accepts "27x Item", "Item x27",
     * "Enchanted Book (Smoldering I)", "Lavatears Rune I" and a bare enchant ("Fire Aspect III", how slayer books drop).
     */
    public static @NotNull OptionalDouble value(@NotNull String item) {
        final DropItemIds.ItemCount count = DropItemIds.parse(item);
        return value(count.name(), count.amount());
    }

    /** Total value of {@code amount} x {@code name} (a name without count), empty if the price is unknown. */
    public static @NotNull OptionalDouble value(@NotNull String name, int amount) {
        final OptionalDouble price = lookUpPrice(name);
        if (price.isEmpty()) {
            ClientUtil.sendDebug("Drops: no price for " + name);
            return price;
        }
        return OptionalDouble.of(price.getAsDouble() * amount);
    }

    /** The price of one item by display name, empty if unknown. */
    public static @NotNull OptionalDouble unitPrice(@NotNull String name) {
        return ItemPriceService.getInstance().getPrice(name);
    }

    private static OptionalDouble lookUpPrice(String name) {
        final ItemPriceService prices = ItemPriceService.getInstance();
        final Matcher book = DropItemIds.BOOK_PATTERN.matcher(name);
        if (book.matches()) {
            return prices.getBookPrice(book.group(1), ItemIdUtil.romanToInt(book.group(2)));
        }
        final Matcher rune = DropItemIds.RUNE_PATTERN.matcher(name);
        if (rune.matches()) {
            return prices.getRunePrice(rune.group(1), ItemIdUtil.romanToInt(rune.group(2)));
        }
        final OptionalDouble price = prices.getPrice(name);
        if (price.isEmpty()) {
            // slayer books drop as just the enchant, e.g. "VERY RARE DROP! (Fire Aspect III)"
            final Matcher enchant = DropItemIds.ENCHANT_PATTERN.matcher(name);
            return enchant.matches()
                    ? prices.getBookPrice(enchant.group(1), ItemIdUtil.romanToInt(enchant.group(2)))
                    : price;
        }
        return price;
    }

}
