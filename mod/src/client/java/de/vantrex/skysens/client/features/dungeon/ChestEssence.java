package de.vantrex.skysens.client.features.dungeon;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An essence reward line of a dungeon or Kuudra chest: "Wither Essence x91", "Crimson Essence x500". Pure.
 * The amount is what Hypixel's chest message shows; the mod never adds a shop perk bonus on top.
 */
public record ChestEssence(String type, long amount) {

    private static final Pattern LINE = Pattern.compile("^(\\w+) Essence x([\\d,]+)$");

    /** The essence of a cleaned reward line, or null if the line is not essence. */
    public static @Nullable ChestEssence parse(String reward) {
        final Matcher matcher = LINE.matcher(reward.trim());
        if (!matcher.matches()) {
            return null;
        }
        return new ChestEssence(matcher.group(1).toUpperCase(Locale.ROOT), Long.parseLong(matcher.group(2).replace(",", "")));
    }

    /** The bazaar id of this essence: {@code ESSENCE_WITHER}. */
    public String priceId() {
        return "ESSENCE_" + this.type;
    }

    /** All essence of a chest as {@code WITHER:91,UNDEAD:120}, null if there is none. */
    public static @Nullable String summarise(List<String> rewards) {
        final StringBuilder out = new StringBuilder();
        for (final String reward : rewards) {
            final ChestEssence essence = parse(reward);
            if (essence != null) {
                out.append(out.isEmpty() ? "" : ",").append(essence.type()).append(':').append(essence.amount());
            }
        }
        return out.isEmpty() ? null : out.toString();
    }
}
