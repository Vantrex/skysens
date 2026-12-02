package de.vantrex.skysens.client.features.garden;

import org.jetbrains.annotations.NotNull;

/**
 * Which pest loot line is a kill (T028). A pest sends one "You received Nx Item for killing a Pest!" line per item it
 * drops, and an Overclocker 3000 comes in the same format, so the rules are SkyHanni's ({@code PestProfitTracker}):
 * a Field Mouse counts once on its Dung line, a Lunar Moth once on its Enchanted Sunflower line, an Overclocker line
 * never, every other line once. Pure.
 */
public final class PestKills {

    private PestKills() {
    }

    /** Whether the loot line of {@code itemId} from pest {@code pestId} ({@code FIELD_MOUSE}, {@code SLUG}) is a kill. */
    public static boolean isKill(@NotNull String pestId, @NotNull String itemId) {
        return switch (pestId) {
            case "FIELD_MOUSE" -> itemId.equals("DUNG");
            case "LUNAR_MOTH" -> itemId.equals("ENCHANTED_SUNFLOWER");
            default -> !itemId.equals("OVERCLOCKER_3000");
        };
    }

}
