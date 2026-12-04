package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu;
import de.vantrex.skysens.client.skyblock.compactor.CompactorSettings;
import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Function;

/**
 * Works out which items of one "[Sacks]" summary are new drops. Pure, unit tested.
 *
 * <p>Since the compactor rework (SkyBlock 0.27.3, 2026-11-17) compactors work inside the sacks: the summary lists the
 * raw drops as added, the compacted raw items as removed and the compacted items as added again ("+1 Enchanted Hard
 * Stone" for "-576 Hard Stone"). Hypixel lists the two directions gross, not netted per item: in the user's logs 94% of
 * the removal counts after the rework are multiples of 4 (92% of 16 or 20, the compaction ratios), 23% before.
 *
 * <p>The rule, so that compaction is value-neutral and nothing is counted twice:
 * <ul>
 *     <li>Every added item is a drop, including raw items that are also removed in the same summary (the removal is
 *     the compaction of what was already in the sack plus these drops).</li>
 *     <li>Removed items are never negative drops: they are compaction or crafting inputs or withdrawals.</li>
 *     <li>Except: an added item that is a <em>compaction output</em> of a removed item is not a drop. It is one when it
 *     is related by name to the removed item ({@link #related}), a higher tier ({@link #isHigherTier}), and only up to
 *     what the removed amount can make.
 *     <ol>
 *         <li>The item's recipe is known ({@link CompactionRecipes}, from the NEU item repo): only its recipe input
 *         counts, and removed / n units are compaction output when the removed amount is a multiple of n (160 Ancient
 *         Claws make 1 Enchanted Ancient Claw, so of "+5 Enchanted Ancient Claw" with "-160 Ancient Claw" 4 are
 *         drops). Name and price play no role then.</li>
 *         <li>No recipe known for the item (repo not loaded, new item), or the removed amount is no multiple of n (a
 *         withdrawal mixed in): the name and price rules above, and with both prices known the price ratio is
 *         snapped to the nearest usual compaction ratio ({@link #COMPACTION_RATIOS}) that divides the removed amount;
 *         exactly removed / ratio units are compaction output.</li>
 *     </ol>
 *     When no ratio fits or a price is unknown: at most removed /
 *     {@value #MIN_COMPACTION_RATIO} units, and when prices are known at most {@value #VALUE_TOLERANCE} x the removed
 *     value. Anything above that cap is a drop.</li>
 * </ul>
 * The player's compactor settings, when read from the compactor menu ({@link CompactorSettings}): an output that is
 * switched off there is never compaction output, all of it is a drop, unless the summary removes whole recipes of its
 * input (a multiple of the recipe amount): then the setting may be stale (changed elsewhere) and that summary uses the
 * rules above ({@link #contradictedSettings}). An output switched on, or not read, uses the rules above. The recipes
 * from the menu lore replace the NEU ones for their output (see {@link CompactorSettings#applyTo}).
 *
 * <p>Otherwise only what the summary lists is used: the added and the removed amounts. How full the sack is and the
 * 25% threshold (switchable per compactor) play no role: they decide when and how much is compacted, and that amount is
 * the removal.
 *
 * <p>Chat drops are subtracted from the added items before this runs (see {@code DropService}).
 */
public final class SackDropResolver {

    /** The smallest compaction ratio (4 Snowballs make a Snow Block); most are 16, 20, 32, 80, 160 or 576. */
    static final int MIN_COMPACTION_RATIO = 4;
    /** How far bazaar prices of the compacted item may be off from the value of its inputs. */
    static final double VALUE_TOLERANCE = 2.0;
    /** How many inputs make one compacted item, the ratios Hypixel uses. */
    static final int[] COMPACTION_RATIOS = {4, 9, 16, 20, 32, 80, 160, 576};

    /** Words that only say which tier or form an item is, never which item family. */
    private static final Set<String> TIER_WORDS = Set.of("enchanted", "block", "of", "the", "refined", "rough", "flawed",
            "fine", "flawless", "perfect", "gemstone", "super", "mutant", "polished", "compacted", "concentrated", "raw",
            "cooked", "baked", "box", "huge", "ingot", "log", "dust", "slice", "stone", "bale", "green", "eye", "mushroom");
    /** Compaction steps whose names share no family word: input word -> output word. */
    private static final Map<String, String> RENAMED_STEPS = Map.of(
            "wheat", "hay",
            "gunpowder", "firework",
            "cocoa", "cookie",
            "hard", "concentrated");
    /** How far up the tiers a word puts an item, for when prices are unknown. */
    private static final Map<String, Integer> TIER_SCORES = Map.ofEntries(
            Map.entry("enchanted", 1), Map.entry("block", 1), Map.entry("refined", 1), Map.entry("super", 1),
            Map.entry("mutant", 1), Map.entry("polished", 1), Map.entry("compacted", 1), Map.entry("concentrated", 2),
            Map.entry("box", 1), Map.entry("huge", 1), Map.entry("cooked", 1), Map.entry("baked", 1), Map.entry("bale", 1),
            Map.entry("flawed", 1), Map.entry("fine", 2), Map.entry("flawless", 3), Map.entry("perfect", 4));
    /** Prefix matches ("slimeball"/"slime", "snowball"/"snow") need this many letters. */
    private static final int MIN_PREFIX = 4;

    /** An item of the summary that is a new drop. */
    public record SackDrop(@NotNull String name, int amount) {
    }

    private SackDropResolver() {
    }

    /**
     * The new drops of a summary, without recipes ({@link CompactionRecipes#EMPTY}).
     */
    public static @NotNull List<SackDrop> resolve(@NotNull List<SackItem> added, @NotNull List<SackItem> removed,
                                                  @NotNull Function<String, OptionalDouble> unitPrice) {
        return resolve(added, removed, unitPrice, CompactionRecipes.EMPTY);
    }

    /**
     * The new drops of a summary.
     *
     * @param added     the added items, chat drops already subtracted
     * @param removed   the removed items
     * @param unitPrice the price of one item by display name, empty if unknown
     * @param recipes   the known compaction recipes, {@link CompactionRecipes#EMPTY} if not loaded
     */
    public static @NotNull List<SackDrop> resolve(@NotNull List<SackItem> added, @NotNull List<SackItem> removed,
                                                  @NotNull Function<String, OptionalDouble> unitPrice,
                                                  @NotNull CompactionRecipes recipes) {
        return resolve(added, removed, unitPrice, recipes, CompactorSettings.UNKNOWN);
    }

    /**
     * The new drops of a summary, with the player's compactor settings.
     *
     * @param recipes  the known compaction recipes, the menu lore recipes already applied
     *                 ({@link CompactorSettings#applyTo})
     * @param settings what the compactor menus said, {@link CompactorSettings#UNKNOWN} if nothing was read
     */
    public static @NotNull List<SackDrop> resolve(@NotNull List<SackItem> added, @NotNull List<SackItem> removed,
                                                  @NotNull Function<String, OptionalDouble> unitPrice,
                                                  @NotNull CompactionRecipes recipes, @NotNull CompactorSettings settings) {
        final Map<String, Integer> gains = sumByName(added);
        final Map<String, Integer> losses = sumByName(removed);
        final List<SackDrop> drops = new ArrayList<>();
        for (final Map.Entry<String, Integer> gain : gains.entrySet()) {
            final int output = switchedOff(gain.getKey(), losses, recipes, settings) ? 0
                    : compactionOutput(gain.getKey(), gain.getValue(), losses, unitPrice, recipes);
            final int left = gain.getValue() - output;
            if (left > 0) {
                drops.add(new SackDrop(gain.getKey(), left));
            }
        }
        return drops;
    }

    /**
     * The added items the compactor menu said are switched off, while the summary removes whole recipes of their input:
     * the setting may be stale, so that summary does not use it. For a debug line; {@link #resolve} checks the same.
     */
    public static @NotNull Set<String> contradictedSettings(@NotNull List<SackItem> added, @NotNull List<SackItem> removed,
                                                            @NotNull CompactionRecipes recipes, @NotNull CompactorSettings settings) {
        final Map<String, Integer> losses = sumByName(removed);
        final Set<String> contradicted = new LinkedHashSet<>();
        for (final String output : sumByName(added).keySet()) {
            if (settings.state(output) == CompactorMenu.State.DISABLED && removesWholeRecipes(output, losses, recipes)) {
                contradicted.add(output);
            }
        }
        return contradicted;
    }

    /** Whether the menu said {@code output} is not compacted and the summary does not contradict that. */
    private static boolean switchedOff(String output, Map<String, Integer> losses, CompactionRecipes recipes,
                                       CompactorSettings settings) {
        return settings.state(output) == CompactorMenu.State.DISABLED && !removesWholeRecipes(output, losses, recipes);
    }

    /** Whether a removed item is a recipe input of {@code output}, removed in a multiple of the recipe amount. */
    private static boolean removesWholeRecipes(String output, Map<String, Integer> losses, CompactionRecipes recipes) {
        for (final Map.Entry<String, Integer> loss : losses.entrySet()) {
            final int perOutput = recipes.amount(output, loss.getKey());
            if (perOutput > 0 && loss.getValue() % perOutput == 0) {
                return true;
            }
        }
        return false;
    }

    /** How many of the added {@code amount} x {@code output} are compaction output of the removed items. */
    private static int compactionOutput(String output, int amount, Map<String, Integer> losses,
                                        Function<String, OptionalDouble> unitPrice, CompactionRecipes recipes) {
        final boolean recipeKnown = !recipes.of(output).isEmpty();
        final OptionalDouble outputPrice = unitPrice.apply(output);
        final boolean outputPriced = outputPrice.isPresent() && outputPrice.getAsDouble() > 0;
        // what the removed items make exactly, where the compaction ratio is known
        int exactOutput = 0;
        // the rest: only an upper limit
        int inputUnits = 0;
        double inputValue = 0;
        boolean valueKnown = true;
        for (final Map.Entry<String, Integer> loss : losses.entrySet()) {
            final String input = loss.getKey();
            if (input.equals(output)) {
                continue;
            }
            if (recipeKnown) {
                // the recipe says what the item is made of; other removed items are not its input, whatever their name
                final int perOutput = recipes.amount(output, input);
                if (perOutput <= 0) {
                    continue;
                }
                if (loss.getValue() % perOutput == 0) {
                    exactOutput += loss.getValue() / perOutput;
                    continue;
                }
                // not whole recipes: something else was taken out as well, only an upper limit is known
            } else if (!related(input, output) || !isHigherTier(output, input, unitPrice)) {
                continue;
            }
            final OptionalDouble price = unitPrice.apply(input);
            final boolean inputPriced = price.isPresent() && price.getAsDouble() > 0;
            if (inputPriced && outputPriced) {
                final int ratio = compactionRatio(loss.getValue(), outputPrice.getAsDouble() / price.getAsDouble());
                if (ratio > 0) {
                    exactOutput += loss.getValue() / ratio;
                    continue;
                }
            }
            inputUnits += loss.getValue();
            if (inputPriced) {
                inputValue += price.getAsDouble() * loss.getValue();
            } else {
                valueKnown = false;
            }
        }
        int cap = inputUnits / MIN_COMPACTION_RATIO;
        if (inputUnits > 0 && valueKnown && outputPriced) {
            cap = Math.min(cap, (int) Math.ceil(VALUE_TOLERANCE * inputValue / outputPrice.getAsDouble()));
        }
        return Math.min(amount, exactOutput + cap);
    }

    /**
     * The compaction ratio for {@code removed} inputs whose output is worth {@code priceRatio} inputs: the known ratio
     * nearest to the price ratio (by factor) that divides the removed amount, if the prices are at most
     * {@value #VALUE_TOLERANCE} x off it. 0 if none fits.
     */
    static int compactionRatio(int removed, double priceRatio) {
        int best = 0;
        double bestOff = VALUE_TOLERANCE;
        for (final int ratio : COMPACTION_RATIOS) {
            if (removed % ratio != 0) {
                continue;
            }
            final double off = Math.max(priceRatio / ratio, ratio / priceRatio);
            if (off <= bestOff) {
                best = ratio;
                bestOff = off;
            }
        }
        return best;
    }

    /**
     * Whether {@code output} can be made from {@code input} by a compactor: the names share a family word
     * ("Hard Stone" / "Enchanted Hard Stone", "Rough Ruby Gemstone" / "Flawed Ruby Gemstone", "Enchanted Gold Ingot" /
     * "Enchanted Gold Block", "Slimeball" / "Enchanted Slime Block"), or are a known renamed step ("Wheat" / "Hay Bale").
     */
    static boolean related(@NotNull String input, @NotNull String output) {
        final List<String> inputWords = words(input);
        final List<String> outputWords = words(output);
        for (final Map.Entry<String, String> step : RENAMED_STEPS.entrySet()) {
            if (inputWords.contains(step.getKey()) && outputWords.contains(step.getValue())) {
                return true;
            }
        }
        for (final String in : inputWords) {
            if (TIER_WORDS.contains(in)) {
                continue;
            }
            for (final String out : outputWords) {
                if (!TIER_WORDS.contains(out) && sameFamily(in, out)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether {@code output} is a higher tier than {@code input}: worth more per item when both prices are known, else
     * more tier words in the name ("Enchanted Gold Block" over "Enchanted Gold Ingot", "Fine" over "Flawed"). With
     * as many tier words ("Enchanted Sugar" / "Enchanted Sugar Cane") it may be; the removed / 4 cap limits that.
     */
    static boolean isHigherTier(@NotNull String output, @NotNull String input, @NotNull Function<String, OptionalDouble> unitPrice) {
        final OptionalDouble outputPrice = unitPrice.apply(output);
        final OptionalDouble inputPrice = unitPrice.apply(input);
        if (outputPrice.isPresent() && inputPrice.isPresent() && outputPrice.getAsDouble() > 0 && inputPrice.getAsDouble() > 0) {
            return outputPrice.getAsDouble() > inputPrice.getAsDouble();
        }
        return tierScore(output) >= tierScore(input);
    }

    private static boolean sameFamily(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        final String shorter = a.length() <= b.length() ? a : b;
        final String longer = shorter == a ? b : a;
        return shorter.length() >= MIN_PREFIX && longer.startsWith(shorter);
    }

    private static int tierScore(String name) {
        int score = 0;
        for (final String word : words(name)) {
            score += TIER_SCORES.getOrDefault(word, 0);
        }
        return score;
    }

    private static List<String> words(String name) {
        final List<String> words = new ArrayList<>();
        for (final String word : name.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    private static Map<String, Integer> sumByName(List<SackItem> items) {
        final Map<String, Integer> sums = new LinkedHashMap<>();
        for (final SackItem item : items) {
            if (item.amount() > 0) {
                sums.merge(item.name(), item.amount(), Integer::sum);
            }
        }
        return sums;
    }

}
