package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The content of {@code config/skysens/cache/compaction-recipes.json}. Pure, unit tested. Keys ({@code fetchedAt},
 * {@code etag}, {@code recipes} -> {@code output}, {@code input}, {@code amount}) are persisted names.
 *
 * @param fetchedAt when the recipes were last downloaded or confirmed unchanged, epoch millis
 * @param etag      the ETag of the downloaded archive, null if the server sent none
 * @param recipes   the recipes
 */
record CompactionRecipeCache(long fetchedAt, @Nullable String etag, @NotNull CompactionRecipes recipes) {

    @NotNull String toJson() {
        final JsonObject root = new JsonObject();
        root.addProperty("fetchedAt", this.fetchedAt);
        if (this.etag != null) {
            root.addProperty("etag", this.etag);
        }
        final JsonArray list = new JsonArray();
        for (final CompactionRecipes.Recipe recipe : this.recipes.all()) {
            final JsonObject entry = new JsonObject();
            entry.addProperty("output", recipe.output());
            entry.addProperty("input", recipe.input());
            entry.addProperty("amount", recipe.amount());
            list.add(entry);
        }
        root.add("recipes", list);
        return root.toString();
    }

    /** Throws a {@link RuntimeException} when the text is not a cache file. */
    static @NotNull CompactionRecipeCache parse(@NotNull String json) {
        final JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        final List<CompactionRecipes.Recipe> recipes = new ArrayList<>();
        for (final JsonElement element : root.getAsJsonArray("recipes")) {
            final JsonObject entry = element.getAsJsonObject();
            recipes.add(new CompactionRecipes.Recipe(entry.get("output").getAsString(), entry.get("input").getAsString(),
                    entry.get("amount").getAsInt()));
        }
        final JsonElement etag = root.get("etag");
        return new CompactionRecipeCache(root.get("fetchedAt").getAsLong(),
                etag == null || etag.isJsonNull() ? null : etag.getAsString(), CompactionRecipes.of(recipes));
    }

}
