package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The crafting materials of every minion tier ({@code WHEAT_GENERATOR_5}) by item id, read from the item files of the
 * NotEnoughUpdates item repo. The previous tier of the same minion, which every tier above 1 takes as an input, is not
 * a material and left out. Immutable and pure (no Minecraft, no I/O of its own).
 */
public final class MinionRecipes {

    public static final MinionRecipes EMPTY = new MinionRecipes(Map.of());

    /** "NotEnoughUpdates-REPO-master/items/WHEAT_GENERATOR_5.json". */
    private static final Pattern ITEM_FILE = Pattern.compile("^[^/]+/items/[A-Z0-9_]+_GENERATOR_\\d+\\.json$");
    private static final Pattern GENERATOR_ID = Pattern.compile("^([A-Z0-9_]+)_GENERATOR_(\\d+)$");
    private static final String[] SLOTS = {"A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3"};
    private static final int MAX_ITEM_FILE_BYTES = 1024 * 1024;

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
        return new MinionRecipes(java.util.Collections.unmodifiableMap(copy));
    }

    /** The materials of {@code <type>_GENERATOR_<tier>}, or null if no recipe is known (tier 1 always has some). */
    public @org.jetbrains.annotations.Nullable List<Material> materials(@NotNull String type, int tier) {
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

    /** Reads the repo's zip archive; only the minion item files are parsed. Does not close the stream. */
    public static @NotNull MinionRecipes readRepoZip(@NotNull InputStream in) throws IOException {
        final Map<String, List<Material>> byMinion = new LinkedHashMap<>();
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
                    final JsonObject item = json.getAsJsonObject();
                    final String id = item.get("internalname") == null ? null : item.get("internalname").getAsString();
                    if (id != null && item.get("recipe") instanceof JsonObject recipe) {
                        final List<Material> materials = materials(id, recipe);
                        if (!materials.isEmpty()) {
                            byMinion.put(id, materials);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // one broken item file must not cost the rest
            }
        }
        return of(byMinion);
    }

    /** The materials of one crafting grid, same ids added up; the previous tier of the minion itself is left out. */
    static @NotNull List<Material> materials(@NotNull String minionId, @NotNull JsonObject recipe) {
        final java.util.regex.Matcher self = GENERATOR_ID.matcher(minionId);
        final String previous = self.matches() ? self.group(1) + "_GENERATOR_" + (Integer.parseInt(self.group(2)) - 1) : "";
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
            if (id.equals(previous) || amount <= 0) {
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

    private static byte[] readLimited(InputStream in) throws IOException {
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
