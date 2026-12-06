package de.vantrex.skysens.shared.networth.model;

/**
 * One line of an item's value: a modifier (enchantment, gemstone, star, ...) or a base price override. Same fields as
 * SkyHelper-Networth's {@code calculation} entries.
 *
 * @param id        what was priced ({@code HOT_POTATO_BOOK}, {@code SHARPNESS_6}, ...)
 * @param type      the rule ({@code HOT_POTATO_BOOK}, {@code ENCHANTMENT}, {@code STAR}, ...)
 * @param price     coins this line adds (negative for reductions such as pet candy)
 * @param count     how many were applied
 * @param star      the star number for essence stars, else {@code null}
 * @param soulbound {@code true} if this part can't be traded (a museum-donated rod part)
 */
public record Calculation(String id, String type, double price, double count, Integer star, boolean soulbound) {

    public Calculation(String id, String type, double price, double count) {
        this(id, type, price, count, null, false);
    }
}
