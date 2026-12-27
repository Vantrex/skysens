package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The crafting materials of every minion tier ({@code WHEAT_GENERATOR_5}) by item id, read from the item files of the
 * NotEnoughUpdates item repo. The minion every tier above 1 takes as an input (the previous tier, or another minion type for
 * the special ones) is not a material and left out. Immutable and pure (no Minecraft, no I/O of its own).
 */
public final class MinionRecipes {

    public static final MinionRecipes EMPTY = new MinionRecipes(Map.of());

    /** "NotEnoughUpdates-REPO-master/items/WHEAT_GENERATOR_5.json". */
    private static final Pattern ITEM_FILE = Pattern.compile("^[^/]+/items/[A-Z0-9_]+_GENERATOR_\\d+\\.json$");
    private static final Pattern GENERATOR_ID = Pattern.compile("^([A-Z0-9_]+)_GENERATOR_(\\d+)$");
    private static final String[] SLOTS = {"A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3"};

    /** {@code amount} of the item {@code id}. */
    public record Material(@NotNull String id, int amount) {
    }

    private final Map<String, List<Material>> byMinion;

    private MinionRecipes(Map<String, List<Material>> byMinion) {
        this.byMinion = byMinion;
    }

    public static @NotNull MinionRecipes of(@NotNull Map<String, List<Material>> byMinion) {
        final Map<String, List<Material>> copy = new LinkedHashMap<>();
        byMinion.forEach((id, list) -> copy.put(id, List.copyOf(list)));
        return new MinionRecipes(Collections.unmodifiableMap(copy));
    }

    /** The materials of {@code <type>_GENERATOR_<tier>}, or null if no recipe is known (tier 1 always has some). */
    public @Nullable List<Material> materials(@NotNull String type, int tier) {
        return this.byMinion.get(type + "_GENERATOR_" + tier);
    }

    public boolean isEmpty() {
        return this.byMinion.isEmpty();
    }

    public int size() {
        return this.byMinion.size();
    }

    public @NotNull Map<String, List<Material>> all() {
        return this.byMinion;
    }

    /** Adds the recipe of a repo item file ({@code entryName}, its {@code bytes}) if it is a minion's; never throws. */
    static void collect(@NotNull String entryName, byte @NotNull [] bytes, @NotNull Map<String, List<Material>> into) {
        if (!ITEM_FILE.matcher(entryName).matches()) {
            return;
        }
        try {
            final JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (json.isJsonObject()) {
                final JsonObject item = json.getAsJsonObject();
                final String id = item.get("internalname") == null ? null : item.get("internalname").getAsString();
                if (id != null && item.get("recipe") instanceof JsonObject recipe) {
                    final List<Material> materials = materials(recipe);
                    if (!materials.isEmpty()) {
                        into.put(id, materials);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // one broken item file must not cost the rest
        }
    }

    /** The materials of one crafting grid, same ids added up; minions used as input are left out. */
    static @NotNull List<Material> materials(@NotNull JsonObject recipe) {
        final Map<String, Integer> amounts = new LinkedHashMap<>();
        for (final String slot : SLOTS) {
            final JsonElement element = recipe.get(slot);
            if (element == null || !element.isJsonPrimitive() || element.getAsString().isBlank()) {
                continue;
            }
            final String value = element.getAsString();
            final int colon = value.lastIndexOf(':');
            final String id = colon < 0 ? value : value.substring(0, colon);
            final int amount = colon < 0 ? 1 : (int) Double.parseDouble(value.substring(colon + 1));
            if (GENERATOR_ID.matcher(id).matches() || amount <= 0) {
                continue;
            }
            amounts.merge(id, amount, Integer::sum);
        }
        final List<Material> out = new ArrayList<>();
        amounts.forEach((id, amount) -> out.add(new Material(id, amount)));
        return out;
    }

    /** The cache file content. */
    public @NotNull JsonObject toJson() {
        final JsonObject root = new JsonObject();
        this.byMinion.forEach((id, list) -> {
            final JsonArray array = new JsonArray();
            for (final Material material : list) {
                final JsonArray pair = new JsonArray();
                pair.add(material.id());
                pair.add(material.amount());
                array.add(pair);
            }
            root.add(id, array);
        });
        return root;
    }

    public static @NotNull MinionRecipes fromJson(@NotNull JsonObject root) {
        final Map<String, List<Material>> byMinion = new LinkedHashMap<>();
        for (final Map.Entry<String, JsonElement> entry : root.entrySet()) {
            final List<Material> list = new ArrayList<>();
            for (final JsonElement pair : entry.getValue().getAsJsonArray()) {
                final JsonArray p = pair.getAsJsonArray();
                list.add(new Material(p.get(0).getAsString(), p.get(1).getAsInt()));
            }
            byMinion.put(entry.getKey(), list);
        }
        return of(byMinion);
    }

}
