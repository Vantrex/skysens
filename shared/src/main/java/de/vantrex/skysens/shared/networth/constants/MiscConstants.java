/*
 * Ported from SkyHelper-Networth constants/misc.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.constants;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** SkyHelper's misc constants: enchantment rules, master stars, recombobulator, enrichments, cosmetic list. */
public final class MiscConstants {

    public static final Map<String, List<String>> BLOCKED_ENCHANTMENTS = Map.of(
            "BONE_BOOMERANG", List.of("OVERLOAD", "POWER", "ULTIMATE_SOUL_EATER"),
            "DEATH_BOW", List.of("OVERLOAD", "POWER", "ULTIMATE_SOUL_EATER"),
            "GARDENING_AXE", List.of("REPLENISH"),
            "GARDENING_HOE", List.of("REPLENISH"),
            "ADVANCED_GARDENING_AXE", List.of("REPLENISH"),
            "ADVANCED_GARDENING_HOE", List.of("REPLENISH"));

    public static final Map<String, Integer> IGNORED_ENCHANTMENTS = Map.of("SCAVENGER", 5);

    public static final List<String> STACKING_ENCHANTMENTS = List.of("EXPERTISE", "COMPACT", "ABSORB", "CULTIVATING",
            "CHAMPION", "HECATOMB", "TOXOPHILITE");

    public static final List<String> IGNORE_SILEX = List.of("PROMISING_SPADE", "PROMISING_AXE");

    public static final List<String> MASTER_STARS = List.of("FIRST_MASTER_STAR", "SECOND_MASTER_STAR",
            "THIRD_MASTER_STAR", "FOURTH_MASTER_STAR", "FIFTH_MASTER_STAR");

    public static final List<String> ALLOWED_RECOMBOBULATED_CATEGORIES = List.of("ACCESSORY", "NECKLACE", "GLOVES",
            "BRACELET", "BELT", "CLOAK", "VACUUM");

    public static final List<String> ALLOWED_RECOMBOBULATED_IDS = List.of(
            "DIVAN_HELMET",
            "DIVAN_CHESTPLATE",
            "DIVAN_LEGGINGS",
            "DIVAN_BOOTS",
            "FERMENTO_HELMET",
            "FERMENTO_CHESTPLATE",
            "FERMENTO_LEGGINGS",
            "FERMENTO_BOOTS",
            "SHADOW_ASSASSIN_CLOAK",
            "STARRED_SHADOW_ASSASSIN_CLOAK");

    public static final List<String> ENRICHMENTS = List.of(
            "TALISMAN_ENRICHMENT_CRITICAL_CHANCE",
            "TALISMAN_ENRICHMENT_CRITICAL_DAMAGE",
            "TALISMAN_ENRICHMENT_DEFENSE",
            "TALISMAN_ENRICHMENT_HEALTH",
            "TALISMAN_ENRICHMENT_INTELLIGENCE",
            "TALISMAN_ENRICHMENT_MAGIC_FIND",
            "TALISMAN_ENRICHMENT_WALK_SPEED",
            "TALISMAN_ENRICHMENT_STRENGTH",
            "TALISMAN_ENRICHMENT_ATTACK_SPEED",
            "TALISMAN_ENRICHMENT_FEROCITY",
            "TALISMAN_ENRICHMENT_SEA_CREATURE_CHANCE");

    public static final Map<String, String> SPECIAL_ENCHANTMENT_NAMES = Map.ofEntries(
            Map.entry("aiming", "Dragon Tracer"),
            Map.entry("pristine", "Prismatic"),
            Map.entry("counter_strike", "Counter-Strike"),
            Map.entry("turbo_cacti", "Turbo-Cacti"),
            Map.entry("turbo_cane", "Turbo-Cane"),
            Map.entry("turbo_carrot", "Turbo-Carrot"),
            Map.entry("turbo_cocoa", "Turbo-Cocoa"),
            Map.entry("turbo_melon", "Turbo-Melon"),
            Map.entry("turbo_mushrooms", "Turbo-Mushrooms"),
            Map.entry("turbo_potato", "Turbo-Potato"),
            Map.entry("turbo_pumpkin", "Turbo-Pumpkin"),
            Map.entry("turbo_warts", "Turbo-Warts"),
            Map.entry("turbo_wheat", "Turbo-Wheat"),
            Map.entry("turbo_rose", "Turbo-Rose"),
            Map.entry("turbo_moonflower", "Turbo-Moonflower"),
            Map.entry("turbo_sunflower", "Turbo-Sunflower"),
            Map.entry("ultimate_reiterate", "Ultimate Duplex"),
            Map.entry("ultimate_bobbin_time", "Ultimate Bobbin' Time"),
            Map.entry("arcane", "Woodsplitter"),
            Map.entry("dragon_hunter", "Gravity"),
            Map.entry("magmarizer", "Pyroclasm"),
            Map.entry("triple_strike", "Triple-Strike"));

    public static final List<String> GEMSTONE_SLOTS = List.of("COMBAT", "OFFENSIVE", "DEFENSIVE", "MINING",
            "UNIVERSAL", "CHISEL");

    /** Despite the name, SkyHelper counts these ids as cosmetic ({@code isOnCosmeticBlacklist}). */
    public static final Set<String> NON_COSMETIC_ITEMS = Set.of(
            "ANCIENT_ELEVATOR",
            "BEDROCK",
            "CREATIVE_MIND",
            "DCTR_SPACE_HELM",
            "DEAD_BUSH_OF_LOVE",
            "DUECES_BUILDER_CLAY",
            "GAME_BREAKER",
            "POTATO_BASKET");

    /** Items whose combined copies share modifiers: each distinct modifier counts once per profile. */
    public static final Set<String> ITEMS_WITH_UNIQUE_MODIFIERS = Set.of("SAFARI_BELT");

    private MiscConstants() {
    }
}
