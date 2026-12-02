package de.vantrex.skysens.client.skyblock.crimson;

import de.vantrex.skysens.client.features.dungeon.KuudraTier;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.skyblock.pet.PetRarity;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything that changes what a Kuudra chest is worth beyond its shown contents, as pure functions:
 * the Crimson Essence bonus (Kuudra pet and the Lava Leech / Komodo Dragon / Tiamat attributes), the Emissary
 * discount on Kuudra keys and the key's recipe price.
 * <p>
 * Sources: wiki "Crimson Essence" (pet +15% to 20%, shards +1% to 13%), "Kuudra Keys" (recipes), SkyHanni
 * {@code InstanceChestProfit} (pet 0.15% per level for Rare, 0.2% for Epic and above) and {@code ItemDiscounts.json}
 * (Emissary discount by reputation). Chat and tab list formats are from the user's logs and SkyHanni's patterns;
 * the Attribute Menu format is from the user's captures, see {@link #parseMenuItem(String, List)}.
 */
public final class CrimsonBonuses {

    public static final String ESSENCE_OF_CRIMSON = "ESSENCE_OF_CRIMSON";
    public static final String ECHO_OF_ESSENCE = "ECHO_OF_ESSENCE";
    public static final String ECHO_OF_ECHOES = "ECHO_OF_ECHOES";

    private static final Pattern REPUTATION_HEADER = Pattern.compile("^(Barbarian|Mage) Reputation:$");
    private static final Pattern REPUTATION_VALUE = Pattern.compile("^([\\d,]+)$");
    /** "+63 Echo of Boxes Attribute (Level 10) MAXED" is in the user's logs, the other form is SkyHanni's. */
    private static final Pattern SYPHON = Pattern.compile(
            "^\\+(\\d+) (.+) Attribute \\(Level (\\d+)\\)(?: - (\\d+) more to upgrade!| MAXED)$");
    private static final Pattern TOGGLE = Pattern.compile("^(.+) is now (enabled|disabled)!$");
    /** "Source: Lava Leech Shard (R26)". */
    private static final Pattern SOURCE = Pattern.compile("^Source: (.+?) \\([A-Z]\\d+\\)$");
    /** "Attribute Level: 1" or "Attribute Level: 10 (MAX!)". */
    private static final Pattern LEVEL_LINE = Pattern.compile("^Attribute Level: (\\d+)(?: \\(MAX!\\))?$");
    private static final Pattern MENU_ITEM = Pattern.compile("^(.+?)(?: ([IVXL]+))?$");

    private CrimsonBonuses() {
    }

    /** A faction's reputation read from the tab list widget. */
    public record Reputation(String faction, int value) {
    }

    /** An attribute (by {@link #attributeKey(String) key}) at a level, enabled unless known otherwise. */
    public record AttributeLevel(String attribute, int level, @Nullable Boolean enabled) {
    }

    /** The reputation widget of the Crimson Isle tab list: "Barbarian Reputation:" then " 19,130". */
    public static @Nullable Reputation parseReputation(List<String> tabLines) {
        for (int i = 0; i + 1 < tabLines.size(); i++) {
            final Matcher header = REPUTATION_HEADER.matcher(tabLines.get(i).trim());
            if (!header.matches()) {
                continue;
            }
            final Matcher value = REPUTATION_VALUE.matcher(tabLines.get(i + 1).trim());
            if (value.matches()) {
                return new Reputation(header.group(1), Integer.parseInt(value.group(1).replace(",", "")));
            }
        }
        return null;
    }

    /** The key of an attribute by its in-game name ("Essence of Crimson", also by shard name), null if not one that matters. */
    public static @Nullable String attributeKey(String name) {
        return switch (name.trim().toLowerCase(Locale.ROOT).replace(" shard", "")) {
            case "essence of crimson", "lava leech" -> ESSENCE_OF_CRIMSON;
            case "echo of essence", "komodo dragon" -> ECHO_OF_ESSENCE;
            case "echo of echoes", "tiamat" -> ECHO_OF_ECHOES;
            default -> null;
        };
    }

    /** A syphon chat line ("+12 Essence of Crimson Attribute (Level 4) - 8 more to upgrade!"): its attribute and level. */
    public static @Nullable AttributeLevel parseSyphon(String line) {
        final Matcher matcher = SYPHON.matcher(line.trim());
        if (!matcher.matches()) {
            return null;
        }
        final String key = attributeKey(matcher.group(2));
        return key == null ? null : new AttributeLevel(key, Integer.parseInt(matcher.group(3)), null);
    }

    /** "Essence of Crimson is now enabled!" */
    public static @Nullable AttributeLevel parseToggle(String line) {
        final Matcher matcher = TOGGLE.matcher(line.trim());
        if (!matcher.matches()) {
            return null;
        }
        final String key = attributeKey(matcher.group(1));
        return key == null ? null : new AttributeLevel(key, -1, matcher.group(2).equals("enabled"));
    }

    /**
     * An Attribute Menu item by its stripped name and lore. Format from the user's captures:
     * <ul>
     *     <li>unlocked: the name carries the roman level ("Mangrove Collector I"), the lore has "Source: Seagull Shard (U28)",
     *     "Enabled: Yes/No" and "Attribute Level: 1"</li>
     *     <li>maxed: "Dwarven Training X", "Attribute Level: 10 (MAX!)"</li>
     *     <li>locked: no level in the name, no Enabled line, "Syphon 1 shard to unlock!" (counts as level 0)</li>
     * </ul>
     * The level comes from the "Attribute Level:" line, else from the roman numeral in the name. The attribute is found by the
     * name or by the shard in the "Source:" line. Lines other mods add (e.g. "Bazaar Buy Price") are ignored. Returns null
     * for other items.
     */
    public static @Nullable AttributeLevel parseMenuItem(String name, List<String> lore) {
        String key = null;
        int nameLevel = 0;
        final Matcher matcher = MENU_ITEM.matcher(name.trim());
        if (matcher.matches()) {
            key = attributeKey(matcher.group(1));
            if (matcher.group(2) != null) {
                nameLevel = ItemIdUtil.romanToInt(matcher.group(2));
            }
        }
        Boolean enabled = null;
        int lineLevel = -1;
        for (final String line : lore) {
            final String text = line.trim();
            final Matcher source = SOURCE.matcher(text);
            final Matcher levelLine = LEVEL_LINE.matcher(text);
            if (key == null && source.matches()) {
                key = attributeKey(source.group(1));
            } else if (levelLine.matches()) {
                lineLevel = Integer.parseInt(levelLine.group(1));
            } else if (text.equals("Enabled: Yes")) {
                enabled = true;
            } else if (text.equals("Enabled: No")) {
                enabled = false;
            }
        }
        return key == null ? null : new AttributeLevel(key, lineLevel >= 0 ? lineLevel : nameLevel, enabled);
    }

    /** Extra Crimson Essence from the active Kuudra pet, as a fraction: 0.15% per level (Rare), 0.2% (Epic and above). */
    public static double petBonus(PetRarity rarity, int level) {
        return switch (rarity) {
            case RARE -> 0.0015 * level;
            case EPIC, LEGENDARY, MYTHIC, DIVINE -> 0.002 * level;
            default -> 0;
        };
    }

    /**
     * Extra Crimson Essence from the attributes, as a fraction. Essence of Crimson gives +1% per level (to 10%), Echo of
     * Essence makes essence attributes 2% per level stronger, Echo of Echoes makes echo attributes 5% per level stronger.
     * Maximum 10% x (1 + 20% x (1 + 50%)) = 13%, the wiki's maximum.
     */
    public static double shardBonus(int essenceOfCrimson, int echoOfEssence, int echoOfEchoes) {
        final double echo = 0.02 * echoOfEssence * (1 + 0.05 * echoOfEchoes);
        return 0.01 * essenceOfCrimson * (1 + echo);
    }

    /** The Emissary's discount on the key's coins by the highest reputation: above 1,000 5%, 3,000 10%, 7,000 15%, 12,000 20%. */
    public static double emissaryDiscount(int reputation) {
        if (reputation > 12_000) {
            return 0.20;
        }
        if (reputation > 7_000) {
            return 0.15;
        }
        if (reputation > 3_000) {
            return 0.10;
        }
        return reputation > 1_000 ? 0.05 : 0;
    }

    /**
     * What a key costs at the Emissary: coins (discounted by reputation, 0 or less = unknown, no discount) plus the tier's
     * amount of the faction's material (Barbarian: Enchanted Red Sand, Mage: Enchanted Mycelium; any other faction, e.g.
     * unknown, the cheaper of the two) plus two Nether Stars.
     */
    public static double keyCost(KuudraTier tier, int reputation, @Nullable String faction, double redSand, double mycelium,
                                 double netherStar) {
        final double coins = tier.keyCoins() * (1 - emissaryDiscount(reputation));
        final double material = "Barbarian".equals(faction) ? redSand : "Mage".equals(faction) ? mycelium : Math.min(redSand, mycelium);
        return coins + tier.keyMaterials() * material + 2 * netherStar;
    }

}
