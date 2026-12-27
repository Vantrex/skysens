package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The crafting recipes that turn n of one item into 1 of another ("160 Ancient Claw -> 1 Enchanted Ancient Claw"),
 * by display name, read from the item files of the NotEnoughUpdates item repo. These are the recipes the Personal
 * Compactors apply inside the sacks. Immutable and pure (no Minecraft, no I/O of its own), unit tested.
 *
 * <p>Which recipes count: a crafting recipe (the item's {@code recipe} object or a {@code recipes} entry of type
 * {@code crafting}) whose filled slots all hold the same item, at least {@value #MIN_AMOUNT} of it in total, and that
 * makes exactly 1 item. That covers every compactor output without a list of them that would go stale; the other
 * single-ingredient crafts it lets in (Snow Block from 4 Snowballs) only matter when a sack summary removes exactly
 * that input and adds that output, which then is that craft.
 */
public final class CompactionRecipes {

    /** No recipes known (repo not loaded yet). */
    public static final CompactionRecipes EMPTY = new CompactionRecipes(Map.of());

    static final int MIN_AMOUNT = 2;
    /** Item files are a few KB; anything bigger is not one. */
    private static final int MAX_ITEM_FILE_BYTES = 1024 * 1024;
    /** "NotEnoughUpdates-REPO-master/items/ENCHANTED_ANCIENT_CLAW.json". */
    private static final Pattern ITEM_FILE = Pattern.compile("^[^/]+/items/[^/]+\\.json$");
    private static final String[] SLOTS = {"A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3"};

    /**
     * One recipe.
     *
     * @param output the display name of the crafted item
     * @param input  the display name of the only ingredient
     * @param amount how many of the ingredient make one output
     */
    public record Recipe(@NotNull String output, @NotNull String input, int amount) {
    }

    /** Normalised output name -> its recipes. */
    private final Map<String, List<Recipe>> byOutput;

    private CompactionRecipes(Map<String, List<Recipe>> byOutput) {
        this.byOutput = byOutput;
    }

    public static @NotNull CompactionRecipes of(@NotNull List<Recipe> recipes) {
        final Map<String, List<Recipe>> byOutput = new LinkedHashMap<>();
        for (final Recipe recipe : recipes) {
            if (recipe.amount() >= MIN_AMOUNT && !key(recipe.output()).isEmpty() && !key(recipe.input()).isEmpty()) {
                byOutput.computeIfAbsent(key(recipe.output()), k -> new ArrayList<>()).add(recipe);
            }
        }
        byOutput.replaceAll((k, list) -> List.copyOf(list));
        return new CompactionRecipes(Collections.unmodifiableMap(byOutput));
    }

    /** The recipes that make this item, empty if none is known. */
    public @NotNull List<Recipe> of(@NotNull String outputName) {
        return this.byOutput.getOrDefault(key(outputName), List.of());
    }

    /** How many of {@code inputName} make one {@code outputName}, 0 if that is no known recipe. */
    public int amount(@NotNull String outputName, @NotNull String inputName) {
        final String input = key(inputName);
        for (final Recipe recipe : this.of(outputName)) {
            if (key(recipe.input()).equals(input)) {
                return recipe.amount();
            }
        }
        return 0;
    }

    /**
     * These recipes with {@code overrides} replacing every recipe of the same output (the compactor menu lore, Hypixel's
     * own recipe, over the NEU repo's).
     */
    public @NotNull CompactionRecipes withOverrides(@NotNull List<Recipe> overrides) {
        final Map<String, List<Recipe>> replaced = new LinkedHashMap<>();
        for (final Recipe recipe : overrides) {
            if (recipe.amount() >= MIN_AMOUNT && !key(recipe.output()).isEmpty() && !key(recipe.input()).isEmpty()) {
                replaced.computeIfAbsent(key(recipe.output()), k -> new ArrayList<>()).add(recipe);
            }
        }
        if (replaced.isEmpty()) {
            return this;
        }
        final List<Recipe> merged = new ArrayList<>();
        for (final Map.Entry<String, List<Recipe>> entry : this.byOutput.entrySet()) {
            if (!replaced.containsKey(entry.getKey())) {
                merged.addAll(entry.getValue());
            }
        }
        replaced.values().forEach(merged::addAll);
        return of(merged);
    }

    public boolean isEmpty() {
        return this.byOutput.isEmpty();
    }

    public int size() {
        int size = 0;
        for (final List<Recipe> recipes : this.byOutput.values()) {
            size += recipes.size();
        }
        return size;
    }

    public @NotNull List<Recipe> all() {
        final List<Recipe> all = new ArrayList<>();
        this.byOutput.values().forEach(all::addAll);
        return all;
    }

    /**
     * Names compare without colour codes, symbols (gemstones carry one in the repo: "❤ Flawed Ruby Gemstone") and
     * case.
     */
    public static @NotNull String key(@NotNull String name) {
        return name.replaceAll("§.", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /**
     * Reads the recipes from the repo's zip archive (the GitHub download of a branch). Only {@code items/*.json} is
     * read. Does not close the stream.
     */
    public static @NotNull CompactionRecipes readRepoZip(@NotNull InputStream in) throws IOException {
        final List<JsonObject> items = new ArrayList<>();
        final ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (entry.isDirectory() || !ITEM_FILE.matcher(entry.getName()).matches()) {
                continue;
            }
            final byte[] bytes = readLimited(zip);
            if (bytes == null) {
                continue;
            }
            try {
                final JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
                if (json.isJsonObject()) {
                    items.add(slim(json.getAsJsonObject()));
                }
            } catch (RuntimeException ignored) {
                // one broken item file must not cost the rest
            }
        }
        return fromItems(items);
    }

    static boolean isItemFile(String entryName) {
        return ITEM_FILE.matcher(entryName).matches();
    }

    /** The recipes of the given repo item objects ({@code internalname}, {@code displayname}, {@code recipe(s)}). */
    public static @NotNull CompactionRecipes fromItems(@NotNull List<JsonObject> items) {
        final Map<String, String> names = new HashMap<>();
        for (final JsonObject item : items) {
            final String id = text(item.get("internalname"));
            final String name = text(item.get("displayname"));
            if (id != null && name != null) {
                names.put(id, displayName(name));
            }
        }
        final List<Recipe> recipes = new ArrayList<>();
        for (final JsonObject item : items) {
            final String id = text(item.get("internalname"));
            final String output = id == null ? null : names.get(id);
            if (output == null) {
                continue;
            }
            final List<JsonObject> crafts = new ArrayList<>();
            if (item.get("recipe") instanceof JsonObject recipe) {
                crafts.add(recipe);
            }
            if (item.get("recipes") instanceof JsonArray list) {
                for (final JsonElement element : list) {
                    if (element instanceof JsonObject recipe && "crafting".equals(text(recipe.get("type")))) {
                        crafts.add(recipe);
                    }
                }
            }
            for (final JsonObject craft : crafts) {
                final Recipe recipe = recipe(id, output, craft, names);
                if (recipe != null && !recipes.contains(recipe)) {
                    recipes.add(recipe);
                }
            }
        }
        return of(recipes);
    }

    /** The recipe of one crafting grid if it is "n of one item -> 1", else null. */
    private static @Nullable Recipe recipe(String outputId, String output, JsonObject craft, Map<String, String> names) {
        final JsonElement count = craft.get("count");
        try {
            if (count != null && count.isJsonPrimitive() && count.getAsDouble() != 1) {
                return null;
            }
            String inputId = null;
            int amount = 0;
            for (final String slot : SLOTS) {
                final String value = text(craft.get(slot));
                if (value == null || value.isBlank()) {
                    continue;
                }
                // "ANCIENT_CLAW:32"; ids can contain ':' or ';' themselves, the amount is the last part
                final int colon = value.lastIndexOf(':');
                final String id = colon < 0 ? value : value.substring(0, colon);
                final int slotAmount = colon < 0 ? 1 : (int) Double.parseDouble(value.substring(colon + 1));
                if (inputId != null && !inputId.equals(id)) {
                    return null;
                }
                inputId = id;
                amount += slotAmount;
            }
            final String input = inputId == null ? null : names.get(inputId);
            if (input == null || inputId.equals(outputId) || amount < MIN_AMOUNT) {
                return null;
            }
            return new Recipe(output, input, amount);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Keeps only what {@link #fromItems} reads, so 9,000 item files don't stay in memory with their lore. */
    static JsonObject slim(JsonObject item) {
        final JsonObject slim = new JsonObject();
        for (final String key : new String[]{"internalname", "displayname", "recipe", "recipes"}) {
            if (item.has(key)) {
                slim.add(key, item.get(key));
            }
        }
        return slim;
    }

    private static String displayName(String name) {
        return name.replaceAll("§.", "").replaceAll("[^\\p{L}\\p{N}\\p{P}\\p{Zs}]", "").trim();
    }

    private static @Nullable String text(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    static byte @Nullable [] readLimited(InputStream in) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        int total = 0;
        for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
            total += read;
            if (total > MAX_ITEM_FILE_BYTES) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

}
