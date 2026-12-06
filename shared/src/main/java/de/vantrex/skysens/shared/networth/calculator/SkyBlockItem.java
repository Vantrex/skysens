/*
 * Ported from SkyHelper-Networth calculators/helpers/SkyBlockItemNetworthHelper.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * The working state of one SkyBlock item while its value is calculated (SkyHelper's
 * {@code SkyBlockItemNetworthHelper}). Fields are public and mutable on purpose: the handlers update them in order,
 * as in the original.
 */
public final class SkyBlockItem {

    private static final List<String> SOULBOUND_LINES = List.of("* Co-op Soulbound *", "* Soulbound *");
    private static final List<String> COLORED_HATS = List.of("PARTY_HAT_CRAB", "PARTY_HAT_CRAB_ANIMATED",
            "BALLOON_HAT_2024", "BALLOON_HAT_2025");
    private static final List<String> NAMES_WITH_TIER = List.of("Beastmaster Crest", "Griffin Upgrade Stone",
            "Wisp Upgrade Stone");

    public final NwItem source;
    public final ItemCatalog catalog;
    public final Map<String, Object> extraAttributes;
    /** The Hypixel id as on the item. */
    public final String baseItemId;
    /** The id the base price is looked up with; changed by {@link #getBasePrice}. */
    public String itemId;
    public String itemName;
    /** The catalog entry of {@link #baseItemId}, or {@link CatalogItem#UNKNOWN}. */
    public final CatalogItem skyblockItem;
    public final List<String> itemLore;
    public final long count;

    public boolean nonCosmetic;
    public List<Calculation> calculation = new ArrayList<>();
    public double basePrice;
    public double price;
    public double soulboundPortion;

    public SkyBlockItem(NwItem item, ItemCatalog catalog) {
        this.source = item;
        this.catalog = catalog;
        this.extraAttributes = item.extra();
        this.baseItemId = item.resolvedId();
        this.itemId = baseItemId;
        this.skyblockItem = catalog.find(baseItemId).orElse(CatalogItem.UNKNOWN);
        this.itemName = initialName(item, skyblockItem, baseItemId);
        this.itemLore = item.lore();
        this.count = item.count();
    }

    private static String initialName(NwItem item, CatalogItem catalogItem, String id) {
        if (item.name() != null) {
            return Js.stripFormatting(item.name());
        }
        if (catalogItem.name() != null) {
            return Js.stripFormatting(catalogItem.name());
        }
        return Js.titleCase(id);
    }

    /** An attribute of the item ({@code extraAttributes[key]}), or {@code null}. */
    public Object attr(String key) {
        return extraAttributes.get(key);
    }

    /** {@code Number(extraAttributes[key])}. */
    public double num(String key) {
        return Js.num(extraAttributes.get(key));
    }

    /** Adds one calculation line to {@link #price}. */
    public void add(Calculation line) {
        price += line.price();
        calculation.add(line);
    }

    /** The id the base price is looked up with (skins, runes, editions, cakes, shiny, fragged). */
    public String getItemId(Prices prices) {
        Object skin = attr("skin");
        if (Js.truthy(skin) && !nonCosmetic) {
            String skinnedId = itemId + "_SKINNED_" + Js.str(skin);
            OptionalDouble skinned = prices.find(skinnedId);
            OptionalDouble base = prices.find(itemId);
            if (prices.has(skinnedId) && base.isPresent() && skinned.getAsDouble() > base.getAsDouble()) {
                return skinnedId;
            }
        }

        if ("PARTY_HAT_SLOTH".equals(itemId) && Js.truthy(attr("party_hat_emoji"))) {
            String emojiId = itemId + "_" + Js.upper(Js.str(attr("party_hat_emoji")));
            if (prices.has(emojiId)) {
                return emojiId;
            }
        }

        if ((isUniqueRune() || isRune()) && !nonCosmetic) {
            Map.Entry<String, Object> rune = Js.map(attr("runes")).entrySet().iterator().next();
            return Js.upper("RUNE_" + rune.getKey() + "_" + Js.str(rune.getValue()));
        }

        if ("NEW_YEAR_CAKE".equals(itemId)) {
            return "NEW_YEAR_CAKE_" + Js.str(attr("new_years_cake"));
        }

        if (Js.in(COLORED_HATS, itemId) && Js.truthy(attr("party_hat_color"))) {
            return itemId + "_" + Js.upper(Js.str(attr("party_hat_color")));
        }

        if ("DCTR_SPACE_HELM".equals(itemId) && extraAttributes.containsKey("edition")) {
            return "DCTR_SPACE_HELM_EDITIONED";
        }

        if ("CREATIVE_MIND".equals(itemId) && !Js.truthy(attr("edition"))) {
            return "CREATIVE_MIND_UNEDITIONED";
        }

        if ("ANCIENT_ELEVATOR".equals(itemId) && extraAttributes.containsKey("edition")) {
            return "ANCIENT_ELEVATOR_EDITIONED";
        }

        if (Js.truthy(attr("is_shiny")) && prices.has(itemId + "_SHINY")) {
            return itemId + "_SHINY";
        }

        if (itemId != null && itemId.startsWith("STARRED_") && !prices.has(itemId) && prices.has(itemId.substring(8))) {
            return itemId.substring(8);
        }

        return itemId;
    }

    /** The display name, with the tier or boost type added where SkyHelper adds it. */
    public String getItemName() {
        if (NAMES_WITH_TIER.contains(itemName)) {
            String tier = skyblockItem.tier() != null ? Js.titleCase(skyblockItem.tier().replace('_', ' ')) : "Unknown";
            return itemName + " (" + tier + ")";
        }

        if (itemName.endsWith(" Exp Boost")) {
            String id = skyblockItem.id();
            String type = id != null ? Js.titleCase(id.substring(id.lastIndexOf('_') + 1)) : "Unknown";
            return itemName + " (" + type + ")";
        }

        return itemName;
    }

    public boolean isRune() {
        return "RUNE".equals(itemId) && Js.nonEmpty(attr("runes"));
    }

    public boolean isUniqueRune() {
        return "UNIQUE_RUNE".equals(itemId) && Js.nonEmpty(attr("runes"));
    }

    /** The last lore line without formatting, or {@code null} if there is no lore. */
    public String lastLoreLine() {
        return itemLore.isEmpty() ? null : Js.stripFormatting(itemLore.getLast());
    }

    public boolean isCosmetic() {
        String testId = Js.upper(Js.str(itemId) + itemName);
        boolean isSkinOrDye = testId.contains("DYE") || testId.contains("SKIN");
        String lastLine = lastLoreLine();
        boolean isCosmetic = "COSMETIC".equals(skyblockItem.category())
                || (lastLine != null && lastLine.contains("COSMETIC"));
        boolean isMemento = "MEMENTO".equals(skyblockItem.category());
        boolean isOnCosmeticBlacklist = Js.in(MiscConstants.NON_COSMETIC_ITEMS, baseItemId);

        return isCosmetic || isSkinOrDye || isMemento || isOnCosmeticBlacklist || isRune() || isUniqueRune();
    }

    public boolean isRecombobulated() {
        return num("rarity_upgrades") > 0 && !Js.truthy(attr("item_tier"));
    }

    /** Donated to the museum, or a "Soulbound" / "Co-op Soulbound" lore line. */
    public boolean isSoulbound() {
        if (Js.truthy(attr("donated_museum"))) {
            return true;
        }
        for (String line : itemLore) {
            if (SOULBOUND_LINES.contains(Js.stripFormatting(line).trim())) {
                return true;
            }
        }
        return false;
    }

    /** Resolves the name and the price id and sets {@link #basePrice} (price x count). */
    public void getBasePrice(Prices prices) {
        itemName = getItemName();
        itemId = getItemId(prices);
        basePrice = prices.get(itemId) * count;
    }
}
