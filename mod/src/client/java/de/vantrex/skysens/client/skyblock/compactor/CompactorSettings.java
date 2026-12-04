package de.vantrex.skysens.client.skyblock.compactor;

import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An immutable snapshot of what the compactor menus said, for the sack drop check: which outputs the current profile
 * compacts, and the recipes Hypixel shows in the item lore (of all profiles; recipes don't depend on the profile). Pure,
 * unit tested.
 */
public final class CompactorSettings {

    /** Nothing read. */
    public static final CompactorSettings UNKNOWN = new CompactorSettings(Map.of(), List.of());

    /** Normalised output name -> ENABLED / DISABLED. */
    private final Map<String, CompactorMenu.State> states;
    private final List<CompactionRecipes.Recipe> recipes;

    private CompactorSettings(Map<String, CompactorMenu.State> states, List<CompactionRecipes.Recipe> recipes) {
        this.states = states;
        this.recipes = recipes;
    }

    /**
     * The settings from the saved menu readings.
     *
     * @param profile    the current profile's data, null if the profile is not known
     * @param allProfiles every profile's data, for the recipes
     */
    public static @NotNull CompactorSettings of(@Nullable CompactorRepository.ProfileData profile,
                                                @NotNull Collection<CompactorRepository.ProfileData> allProfiles) {
        final Map<String, CompactorMenu.State> states = new HashMap<>();
        if (profile != null) {
            for (final CompactorRepository.CompactorData compactor : profile.compactors.values()) {
                for (final Map.Entry<String, CompactorRepository.ItemData> item : compactor.items.entrySet()) {
                    final Boolean enabled = item.getValue() == null ? null : item.getValue().enabled;
                    if (enabled == null) {
                        continue;
                    }
                    // the same output in two compactors: enabled in one is enough
                    states.merge(CompactionRecipes.key(item.getKey()), enabled ? CompactorMenu.State.ENABLED : CompactorMenu.State.DISABLED,
                            (a, b) -> a == CompactorMenu.State.ENABLED ? a : b);
                }
            }
        }
        final Map<String, CompactionRecipes.Recipe> recipes = new LinkedHashMap<>();
        for (final CompactorRepository.ProfileData data : allProfiles) {
            for (final CompactorRepository.CompactorData compactor : data.compactors.values()) {
                for (final Map.Entry<String, CompactorRepository.ItemData> item : compactor.items.entrySet()) {
                    final CompactorRepository.ItemData value = item.getValue();
                    if (value != null && value.input != null && value.amount >= 2) {
                        recipes.putIfAbsent(CompactionRecipes.key(item.getKey()) + "<-" + CompactionRecipes.key(value.input),
                                new CompactionRecipes.Recipe(item.getKey(), value.input, value.amount));
                    }
                }
            }
        }
        return new CompactorSettings(Map.copyOf(states), List.copyOf(new ArrayList<>(recipes.values())));
    }

    /** Built directly from output name -> state and lore recipes (tests). */
    public static @NotNull CompactorSettings fromStates(@NotNull Map<String, CompactorMenu.State> states,
                                                        @NotNull List<CompactionRecipes.Recipe> recipes) {
        final Map<String, CompactorMenu.State> normalised = new HashMap<>();
        states.forEach((name, state) -> normalised.put(CompactionRecipes.key(name), state));
        return new CompactorSettings(Map.copyOf(normalised), List.copyOf(recipes));
    }

    /** Whether the menu said this output is compacted: ENABLED, DISABLED, or UNKNOWN when not read. */
    public @NotNull CompactorMenu.State state(@NotNull String output) {
        return this.states.getOrDefault(CompactionRecipes.key(output), CompactorMenu.State.UNKNOWN);
    }

    /** The recipes from the item lore, Hypixel's own; they take precedence over the NEU recipes. */
    public @NotNull List<CompactionRecipes.Recipe> recipes() {
        return this.recipes;
    }

    /** The NEU recipes with the lore recipes over them. */
    public @NotNull CompactionRecipes applyTo(@NotNull CompactionRecipes neu) {
        return this.recipes.isEmpty() ? neu : neu.withOverrides(this.recipes);
    }

}
