package de.vantrex.skysens.client.skyblock.recipe;

import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes.Recipe;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The item files are excerpts of the NotEnoughUpdates item repo (2026-12-03): the keys the parser reads, values
 * unchanged.
 */
class CompactionRecipesTest {

    private static final String FIVE_SLOTS = "\"A1\":\"\",\"A2\":\"%1$s\",\"A3\":\"\",\"B1\":\"%1$s\",\"B2\":\"%1$s\",\"B3\":\"%1$s\","
            + "\"C1\":\"\",\"C2\":\"%1$s\",\"C3\":\"\"";

    /** File name -> content, as in the repo's zip. */
    private static Map<String, String> repo() {
        final Map<String, String> files = new LinkedHashMap<>();
        files.put("items/ANCIENT_CLAW.json", "{\"displayname\":\"\u00a79Ancient Claw\",\"internalname\":\"ANCIENT_CLAW\"}");
        // the old "recipe" object
        files.put("items/ENCHANTED_ANCIENT_CLAW.json", "{\"displayname\":\"\u00a75Enchanted Ancient Claw\","
                + "\"internalname\":\"ENCHANTED_ANCIENT_CLAW\",\"recipe\":{" + FIVE_SLOTS.formatted("ANCIENT_CLAW:32") + "}}");
        files.put("items/GOLD_INGOT.json", "{\"displayname\":\"\u00a7fGold Ingot\",\"internalname\":\"GOLD_INGOT\"}");
        files.put("items/GOLD_BLOCK.json", "{\"displayname\":\"\u00a7fBlock of Gold\",\"internalname\":\"GOLD_BLOCK\"}");
        // the "recipes" list: the id is ENCHANTED_GOLD, the name "Enchanted Gold Ingot"; the second recipe makes 9
        files.put("items/ENCHANTED_GOLD.json", "{\"displayname\":\"\u00a7aEnchanted Gold Ingot\",\"internalname\":\"ENCHANTED_GOLD\","
                + "\"recipes\":[{\"type\":\"crafting\"," + FIVE_SLOTS.formatted("GOLD_INGOT:32") + ",\"count\":1},"
                + "{\"type\":\"crafting\"," + FIVE_SLOTS.formatted("GOLD_BLOCK:32") + ",\"count\":9}]}");
        files.put("items/ENCHANTED_GOLD_BLOCK.json", "{\"displayname\":\"\u00a79Enchanted Gold Block\","
                + "\"internalname\":\"ENCHANTED_GOLD_BLOCK\",\"recipe\":{" + FIVE_SLOTS.formatted("ENCHANTED_GOLD:32") + "}}");
        files.put("items/ENDER_PEARL.json", "{\"displayname\":\"\u00a7fEnder Pearl\",\"internalname\":\"ENDER_PEARL\"}");
        files.put("items/ENCHANTED_ENDER_PEARL.json", "{\"displayname\":\"\u00a7aEnchanted Ender Pearl\","
                + "\"internalname\":\"ENCHANTED_ENDER_PEARL\",\"recipe\":{" + FIVE_SLOTS.formatted("ENDER_PEARL:4") + "}}");
        files.put("items/SNOW_BALL.json", "{\"displayname\":\"\u00a7fSnowball\",\"internalname\":\"SNOW_BALL\"}");
        files.put("items/SNOW_BLOCK.json", "{\"displayname\":\"\u00a7fSnow Block\",\"internalname\":\"SNOW_BLOCK\",\"recipe\":{"
                + "\"A1\":\"SNOW_BALL:1\",\"A2\":\"SNOW_BALL:1\",\"A3\":\"\",\"B1\":\"SNOW_BALL:1\",\"B2\":\"SNOW_BALL:1\",\"B3\":\"\","
                + "\"C1\":\"\",\"C2\":\"\",\"C3\":\"\"}}");
        // two different ingredients: no compaction (shape of a real mixed recipe, ids shortened)
        files.put("items/MIXED.json", "{\"displayname\":\"\u00a7fMixed\",\"internalname\":\"MIXED\",\"recipe\":{"
                + "\"A1\":\"GOLD_INGOT:1\",\"A2\":\"ENDER_PEARL:1\",\"A3\":\"\",\"B1\":\"\",\"B2\":\"\",\"B3\":\"\",\"C1\":\"\",\"C2\":\"\",\"C3\":\"\"}}");
        // not an item file, and a broken one
        files.put("constants/misc.json", "{\"internalname\":\"X\",\"displayname\":\"X\",\"recipe\":{\"A1\":\"GOLD_INGOT:5\"}}");
        files.put("items/BROKEN.json", "{not json");
        return files;
    }

    private static CompactionRecipes parsed() throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("NotEnoughUpdates-REPO-master/"));
            zip.closeEntry();
            for (final Map.Entry<String, String> file : repo().entrySet()) {
                zip.putNextEntry(new ZipEntry("NotEnoughUpdates-REPO-master/" + file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return CompactionRecipes.readRepoZip(new ByteArrayInputStream(bytes.toByteArray()));
    }

    @Test
    void readsSingleIngredientRecipesFromTheRepoZip() throws IOException {
        final CompactionRecipes recipes = parsed();
        assertEquals(5, recipes.size(), recipes.all().toString());
        assertEquals(List.of(new Recipe("Enchanted Ancient Claw", "Ancient Claw", 160)), recipes.of("Enchanted Ancient Claw"));
        assertEquals(160, recipes.amount("Enchanted Gold Ingot", "Gold Ingot"));
        assertEquals(160, recipes.amount("Enchanted Gold Block", "Enchanted Gold Ingot"));
        assertEquals(20, recipes.amount("Enchanted Ender Pearl", "Ender Pearl"));
        assertEquals(4, recipes.amount("Snow Block", "Snowball"));
    }

    @Test
    void leavesOutOtherRecipes() throws IOException {
        final CompactionRecipes recipes = parsed();
        // makes 9, not 1
        assertEquals(0, recipes.amount("Enchanted Gold Ingot", "Block of Gold"));
        assertTrue(recipes.of("Mixed").isEmpty());
        assertTrue(recipes.of("X").isEmpty());
        assertTrue(recipes.of("Ancient Claw").isEmpty());
        assertEquals(0, recipes.amount("Enchanted Ancient Claw", "Gold Ingot"));
    }

    @Test
    void namesCompareWithoutColoursSymbolsAndCase() {
        final CompactionRecipes recipes = CompactionRecipes.of(List.of(
                new Recipe("\u2764 Flawed Ruby Gemstone", "\u2764 Rough Ruby Gemstone", 80)));
        assertEquals(80, recipes.amount("Flawed Ruby Gemstone", "rough ruby gemstone"));
        assertEquals(80, recipes.amount("\u00a7aFlawed Ruby Gemstone", "Rough Ruby Gemstone"));
    }

    @Test
    void cacheFileRoundTrip() throws IOException {
        final CompactionRecipeCache cache = new CompactionRecipeCache(1_796_260_000_000L, "\"abc\"", parsed());
        final CompactionRecipeCache read = CompactionRecipeCache.parse(cache.toJson());
        assertEquals(cache.fetchedAt(), read.fetchedAt());
        assertEquals("\"abc\"", read.etag());
        assertEquals(cache.recipes().all(), read.recipes().all());
        assertNull(CompactionRecipeCache.parse("{\"fetchedAt\":5,\"recipes\":[]}").etag());
        assertTrue(CompactionRecipes.EMPTY.isEmpty());
    }

}
