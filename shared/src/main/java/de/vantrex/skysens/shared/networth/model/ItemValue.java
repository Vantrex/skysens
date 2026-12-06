package de.vantrex.skysens.shared.networth.model;

import java.util.List;

/**
 * The value of one item in one run (one price mode, all or non-cosmetic).
 *
 * @param category         the category it was given in
 * @param identity         {@link NwItem#identity()}, passed through
 * @param itemId           Hypixel id (pets: the pet type, as SkyHelper)
 * @param customId         the id that priced the base ({@code HYPERION}, {@code LVL_100_LEGENDARY_ENDER_DRAGON},
 *                         {@code RUNE_MUSIC_3}, ...)
 * @param name             display name without formatting
 * @param count            stack size
 * @param price            total value, base included
 * @param basePrice        value of the item itself (count included), without modifiers
 * @param soulboundPortion the part of a tradeable item that is soulbound (a donated rod part); 0 for soulbound items
 * @param calculation      the modifier lines
 * @param soulbound        the whole item is soulbound (lore line, {@code donated_museum}, soulbound pet type)
 * @param cosmetic         SkyHelper's cosmetic flag
 * @param npcPriced        the base price came from the NPC sell price (no market price)
 * @param unpriced         no price at all: the value is 0
 * @param petLevel         the pet level, {@code null} for non-pets
 * @param item             the input item
 */
public record ItemValue(String category, String identity, String itemId, String customId, String name, long count,
        double price, double basePrice, double soulboundPortion, List<Calculation> calculation, boolean soulbound,
        boolean cosmetic, boolean npcPriced, boolean unpriced, Integer petLevel, NwItem item) {

    public ItemValue {
        calculation = List.copyOf(calculation);
    }

    /** The soulbound part of {@link #price()}: all of it for a soulbound item, else {@link #soulboundPortion()}. */
    public double soulboundValue() {
        return soulbound ? price : soulboundPortion;
    }
}
