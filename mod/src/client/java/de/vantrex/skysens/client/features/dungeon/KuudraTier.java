package de.vantrex.skysens.client.features.dungeon;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Kuudra tiers (T1-T5) by their in-game names, for the key of a {@code drop.chest} ({@code KUUDRA_T5}). Pure.
 * <p>
 * Verified against real logs: the chat line "Vantrex entered Kuudra's Hollow, Infernal Tier!" and the key purchase
 * "You bought Fiery Kuudra Key!". The paid chest's cost lore is assumed to name the same key ("Fiery Kuudra Key").
 */
public enum KuudraTier {

    BASIC(1, "Basic", 200_000, 2),
    HOT(2, "Hot", 400_000, 4),
    BURNING(3, "Burning", 750_000, 16),
    FIERY(4, "Fiery", 1_500_000, 40),
    INFERNAL(5, "Infernal", 3_000_000, 80);

    private static final Pattern ENTERED = Pattern.compile("^(?:\\[[^\\]]+\\] )?(\\w+) entered Kuudra's Hollow, (\\w+) Tier!$");
    private static final Pattern KEY = Pattern.compile("^(\\w+) Kuudra Key$");

    private final int number;
    private final String displayName;
    private final long keyCoins;
    private final int keyMaterials;

    KuudraTier(int number, String displayName, long keyCoins, int keyMaterials) {
        this.number = number;
        this.displayName = displayName;
        this.keyCoins = keyCoins;
        this.keyMaterials = keyMaterials;
    }

    /** Coins the Emissary asks for this tier's key before the reputation discount (NEU repo, Emissary npc_shop recipes). */
    public long keyCoins() {
        return this.keyCoins;
    }

    /** Enchanted Red Sand (Barbarian) or Enchanted Mycelium (Mage) in this tier's key recipe; the recipe also has 2 Nether Stars. */
    public int keyMaterials() {
        return this.keyMaterials;
    }

    public int number() {
        return this.number;
    }

    /** BI key of the tier's chests: {@code KUUDRA_T5}. */
    public String biKey() {
        return "KUUDRA_T" + this.number;
    }

    /** The bazaar id of this tier's key, e.g. {@code KUUDRA_FIERY_TIER_KEY} (the basic key has no tier name in the id). */
    public String keyId() {
        return this == BASIC ? "KUUDRA_TIER_KEY" : "KUUDRA_" + this.name() + "_TIER_KEY";
    }

    public static @Nullable KuudraTier byName(String name) {
        for (final KuudraTier tier : values()) {
            if (tier.displayName.equalsIgnoreCase(name)) {
                return tier;
            }
        }
        return null;
    }

    /** The tier of a key name: "Fiery Kuudra Key" is T4. Null for other keys. */
    public static @Nullable KuudraTier ofKey(String keyName) {
        final Matcher matcher = KEY.matcher(keyName.trim());
        return matcher.matches() ? byName(matcher.group(1)) : null;
    }

    /**
     * The tier named by the lore of a Kuudra chest's info item (slot 49): a line with "kuudra" and the tier name,
     * e.g. "Fiery Tier Kuudra" or "Infernal Kuudra Key". Other lines (and lines other mods add) don't count. Null if none.
     */
    public static @Nullable KuudraTier ofInfoLore(List<String> lore) {
        for (final String line : lore) {
            final String lower = line.toLowerCase(Locale.ROOT);
            if (!lower.contains("kuudra")) {
                continue;
            }
            for (final KuudraTier tier : values()) {
                if (lower.contains(tier.displayName.toLowerCase(Locale.ROOT))) {
                    return tier;
                }
            }
        }
        return null;
    }

    /**
     * The tier from the chat line "&lt;name&gt; entered Kuudra's Hollow, Infernal Tier!" when it is about {@code player}
     * (the line is also shown for party members), else null.
     */
    public static @Nullable KuudraTier ofEnteredLine(String line, String player) {
        final Matcher matcher = ENTERED.matcher(line.trim());
        if (!matcher.matches() || !matcher.group(1).toLowerCase(Locale.ROOT).equals(player.toLowerCase(Locale.ROOT))) {
            return null;
        }
        return byName(matcher.group(2));
    }

}
