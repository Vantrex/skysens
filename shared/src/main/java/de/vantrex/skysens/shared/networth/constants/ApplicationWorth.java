/*
 * Ported from SkyHelper-Networth constants/applicationWorth.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.constants;

import java.util.Map;

/** How much of an applied item's price counts towards the item it was applied to. */
public final class ApplicationWorth {

    public static final double ENRICHMENT = 0.5;
    public static final double FARMING_FOR_DUMMIES = 0.5;
    public static final double OVERCLOCKER_3000 = 0.9;
    public static final double GEMSTONE_POWER_SCROLL = 0.5;
    public static final double WOOD_SINGULARITY = 0.5;
    public static final double ART_OF_WAR = 0.6;
    public static final double FUMING_POTATO_BOOK = 0.6;
    public static final double GEMSTONE_SLOTS = 0.6;
    public static final double RUNES = 0.6;
    public static final double TUNED_TRANSMISSION = 0.7;
    public static final double POCKET_SACK_IN_A_SACK = 0.7;
    public static final double ESSENCE = 0.75;
    public static final double SILEX = 0.75;
    public static final double ART_OF_PEACE = 0.8;
    public static final double DIVAN_POWDER_COATING = 0.8;
    public static final double ENCHANTMENT_UPGRADES = 0.8;
    public static final double JALAPENO_BOOK = 0.8;
    public static final double MANA_DISINTEGRATOR = 0.8;
    public static final double RECOMBOBULATOR = 0.8;
    public static final double THUNDER_IN_A_BOTTLE = 0.8;
    public static final double ENCHANTMENTS = 0.85;
    public static final double SHENS_AUCTION_PRICE = 0.85;
    public static final double BOOSTER = 0.8;
    public static final double DYE = 0.9;
    public static final double GEMSTONE_CHAMBERS = 0.9;
    public static final double ROD_PART = 1;
    public static final double DRILL_PART = 1;
    public static final double ETHERWARP = 1;
    public static final double MASTER_STAR = 1;
    public static final double GEMSTONE = 1;
    public static final double HOT_POTATO_BOOK = 1;
    public static final double ABILITY_SCROLL = 1;
    public static final double POLARVOID_BOOK = 1;
    public static final double PRESTIGE_ITEM = 1;
    public static final double REFORGE = 1;
    public static final double PET_CANDY = 0.65;
    public static final double SOULBOUND_PET_SKINS = 0.8;
    public static final double SOULBOUND_SKINS = 0.8;
    public static final double PET_ITEM = 1;

    /** Enchantments that are worth less than {@link #ENCHANTMENTS} on an item. */
    public static final Map<String, Double> ENCHANTMENTS_WORTH = Map.of(
            "COUNTER_STRIKE", 0.2,
            "BIG_BRAIN", 0.35,
            "ULTIMATE_INFERNO", 0.35,
            "OVERLOAD", 0.35,
            "ULTIMATE_SOUL_EATER", 0.35,
            "ULTIMATE_FATAL_TEMPO", 0.65);

    private ApplicationWorth() {
    }
}
