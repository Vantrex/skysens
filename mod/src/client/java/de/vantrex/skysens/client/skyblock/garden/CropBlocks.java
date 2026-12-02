package de.vantrex.skysens.client.skyblock.garden;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

/**
 * Which vanilla blocks are Garden crops (T038), by block id path ({@code minecraft:wheat} -> "wheat"). Pure, so it is
 * testable without Minecraft; {@code CropFeverFeature} reads the id and the age of the broken block.
 */
public final class CropBlocks {

    /** The vanilla blocks of the crops Hypixel shows as such (the block ids are the vanilla ones). */
    private static final Map<String, String> VERIFIED = Map.ofEntries(
            Map.entry("wheat", "WHEAT"),
            Map.entry("carrots", "CARROT"),
            Map.entry("potatoes", "POTATO"),
            Map.entry("nether_wart", "NETHER_WART"),
            Map.entry("sugar_cane", "SUGAR_CANE"),
            Map.entry("cactus", "CACTUS"),
            Map.entry("cocoa", "COCOA_BEANS"),
            Map.entry("melon", "MELON"),
            Map.entry("pumpkin", "PUMPKIN"),
            Map.entry("red_mushroom", "MUSHROOM"),
            Map.entry("brown_mushroom", "MUSHROOM"));
    /**
     * UNVERIFIED: the blocks SkyHanni's crop types use for the three flowers (double-tall sunflower, lilac, rose bush).
     * Not confirmed in game; if wrong, remove them here.
     */
    private static final Map<String, String> UNVERIFIED = Map.of(
            "sunflower", "SUNFLOWER",
            "lilac", "MOONFLOWER",
            "rose_bush", "WILD_ROSE");
    /** Crops that only drop when fully grown; a young one that Hypixel replenishes is not counted. */
    private static final Set<String> NEEDS_MATURE = Set.of("WHEAT", "CARROT", "POTATO", "NETHER_WART", "COCOA_BEANS");

    private CropBlocks() {
    }

    /** The crop of a block id path, null if the block is no crop. */
    public static @Nullable String cropOf(String blockPath) {
        final String crop = VERIFIED.get(blockPath);
        return crop != null ? crop : UNVERIFIED.get(blockPath);
    }

    /**
     * The crop that a broken block counts for, or null: crops that need to be grown count only at their maximum age
     * ({@code age} = the block's age, {@code maxAge} = the highest age; both -1 for a block without age).
     */
    public static @Nullable String brokenCrop(String blockPath, int age, int maxAge) {
        final String crop = cropOf(blockPath);
        if (crop == null || (NEEDS_MATURE.contains(crop) && (maxAge < 0 || age < maxAge))) {
            return null;
        }
        return crop;
    }

}
