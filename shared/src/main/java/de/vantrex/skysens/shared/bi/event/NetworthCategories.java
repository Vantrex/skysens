package de.vantrex.skysens.shared.bi.event;

import java.util.List;
import java.util.Set;

/**
 * The 18 networth categories, used as the {@code key} of the {@code networth.value*} and {@code networth.soulbound*}
 * SNAPSHOT events. Persisted names: never rename one.
 */
public final class NetworthCategories {

    public static final String PURSE = "PURSE";
    /** One balance shared by all co-op members: counted once in a co-op total. */
    public static final String BANK_COOP = "BANK_COOP";
    public static final String BANK_PERSONAL = "BANK_PERSONAL";
    public static final String INVENTORY = "INVENTORY";
    public static final String ARMOR = "ARMOR";
    public static final String EQUIPMENT = "EQUIPMENT";
    public static final String WARDROBE = "WARDROBE";
    public static final String ENDER_CHEST = "ENDER_CHEST";
    public static final String BACKPACKS = "BACKPACKS";
    public static final String PETS = "PETS";
    public static final String ACCESSORIES = "ACCESSORIES";
    public static final String SACKS = "SACKS";
    public static final String MUSEUM = "MUSEUM";
    public static final String ESSENCE = "ESSENCE";
    public static final String PERSONAL_VAULT = "PERSONAL_VAULT";
    public static final String QUIVER = "QUIVER";
    public static final String FISHING_BAG = "FISHING_BAG";
    public static final String POTION_BAG = "POTION_BAG";

    /** All categories, in display order. */
    public static final List<String> ALL = List.of(PURSE, BANK_COOP, BANK_PERSONAL, INVENTORY, ARMOR, EQUIPMENT, WARDROBE,
            ENDER_CHEST, BACKPACKS, PETS, ACCESSORIES, SACKS, MUSEUM, ESSENCE, PERSONAL_VAULT, QUIVER, FISHING_BAG,
            POTION_BAG);

    /** Coin categories: only get {@link EventTypes#NETWORTH_VALUE}, no variants. */
    public static final Set<String> COIN_CATEGORIES = Set.of(PURSE, BANK_COOP, BANK_PERSONAL);

    /** True for one of {@link #ALL}. */
    public static boolean isCategory(String key) {
        return ALL.contains(key);
    }

    private NetworthCategories() {
    }
}
