package de.vantrex.skysens.shared.networth.model;

import java.util.List;
import java.util.Map;

/**
 * One item stack as the valuation engine sees it: no Minecraft types, built by the mod from the item's NBT.
 *
 * <p>How the engine values it depends on its shape:
 * <ul>
 *     <li>{@code extra} has a {@code petInfo} map (or JSON string): a pet ({@code PetNetworthCalculator}).</li>
 *     <li>{@code extra} is empty: a basic item, id price x count ({@code BasicItemNetworthCalculator}): sack contents,
 *     essence.</li>
 *     <li>otherwise a SkyBlock item with all modifiers ({@code SkyBlockItemNetworthCalculator}).</li>
 * </ul>
 *
 * <p>What the mod has to prepare (the engine has no NBT or JSON library):
 * <ul>
 *     <li>{@code extra} is the {@code ExtraAttributes} / custom data compound as a plain tree: {@code String},
 *     {@code Long}/{@code Integer}/{@code Double}, {@code Boolean}, {@code List}, {@code Map}. Use
 *     {@code LinkedHashMap} in NBT order: a few rules take the first entry ({@code runes}).</li>
 *     <li>{@code petInfo} may stay a JSON string; the engine parses it. A parsed map is used as is.</li>
 *     <li>{@code new_year_cake_bag_data} (gzipped NBT) must be decoded by the mod into
 *     {@code new_year_cake_bag_years} (list of the cakes' {@code new_years_cake} numbers), as SkyHelper does.</li>
 * </ul>
 *
 * @param itemId   Hypixel item id ({@code ExtraAttributes.id}); used when {@code extra} has no {@code id}
 * @param count    stack size (sack/essence amount for basic items)
 * @param name     display name, formatting codes allowed (they are stripped); may be {@code null}
 * @param lore     lore lines, formatting codes allowed; the engine reads the last line (rarity line with
 *                 {@code COSMETIC}/{@code ACCESSORY}) and the {@code * Soulbound *} / {@code * Co-op Soulbound *} lines
 * @param extra    the extra attributes tree (never {@code null}; empty for basic items)
 * @param identity opaque id the caller uses to match results back to its item (passed through), may be {@code null}
 */
public record NwItem(String itemId, long count, String name, List<String> lore, Map<String, Object> extra,
        String identity) {

    public NwItem {
        lore = lore == null ? List.of() : lore;
        extra = extra == null ? Map.of() : extra;
    }

    /** A basic item: id and amount only (sack contents, essence). */
    public static NwItem basic(String itemId, long count, String name, String identity) {
        return new NwItem(itemId, count, name, List.of(), Map.of(), identity);
    }

    /** The Hypixel id: {@code extra.id} if present, else {@link #itemId()}. */
    public String resolvedId() {
        return extra.get("id") instanceof String id && !id.isEmpty() ? id : itemId;
    }
}
