package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code ESSENCE} container: one item per essence type, Hypixel id {@code ESSENCE_<TYPE>} (the bazaar id the price
 * list uses), count = the balance. Pure, unit tested.
 */
public final class NetworthEssence {

    private static final String PREFIX = "ESSENCE_";

    private NetworthEssence() {
    }

    /**
     * The container's items after a reading: the types read replace their stored amount, the others are kept (a
     * source may show only some types). A balance of 0 removes the type.
     *
     * @param stored   the items stored so far
     * @param balances type in upper snake case ({@code WITHER}, {@code DRAGON}) -> amount
     */
    public static @NotNull List<ItemSnapshot> merge(@NotNull List<ItemSnapshot> stored, @NotNull Map<String, Long> balances) {
        final Map<String, ItemSnapshot> byId = new LinkedHashMap<>();
        stored.forEach(item -> byId.put(item.itemId(), item));
        balances.forEach((type, amount) -> {
            final String id = PREFIX + type.toUpperCase(Locale.ROOT);
            if (amount <= 0) {
                byId.remove(id);
            } else {
                byId.put(id, new ItemSnapshot(-1, id, name(type), amount, "", null, false, false, ""));
            }
        });
        return new ArrayList<>(byId.values());
    }

    /** "WITHER" -> "Wither Essence". */
    private static String name(String type) {
        final StringBuilder name = new StringBuilder();
        for (final String word : type.toLowerCase(Locale.ROOT).split("_")) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
            }
        }
        return name + "Essence";
    }
}
