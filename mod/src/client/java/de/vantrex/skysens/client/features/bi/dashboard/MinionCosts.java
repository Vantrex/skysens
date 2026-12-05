package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.features.bazaar.BazaarOrderBook;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.skyblock.recipe.MinionRecipeService;
import de.vantrex.skysens.client.skyblock.recipe.MinionRecipes;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What missing minion tiers cost (T072): the recipe materials of each tier (the previous tier is assumed in hand),
 * priced at the top buy order or the top sell offer of the bazaar order book. A material the bazaar has no product
 * for falls back to {@link ItemPriceService#getPriceById} (lowest BIN); one without any price makes the cost partial.
 * The recipes and the order book load in the background only while {@link #request()} keeps being called, which the
 * Collections tab does while it is open.
 */
final class MinionCosts {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final long BOOK_MAX_AGE_MS = 5 * 60 * 1000L;
    private static final long RETRY_AFTER_ERROR_MS = 60 * 1000L;

    private static final AtomicBoolean FETCHING = new AtomicBoolean();
    private static volatile @Nullable BazaarOrderBook book;
    private static volatile long nextFetchAt;

    private MinionCosts() {
    }

    /**
     * The cost of some tiers. {@code partial}: {@code unpriced} names what is missing from {@code coins}, which then is
     * a lower bound.
     */
    record Cost(double coins, boolean partial, Set<String> unpriced) {
    }

    /** Keeps recipes and prices loaded and fresh. Never blocks. */
    static void request() {
        MinionRecipeService.getInstance().refreshIfNeeded();
        if (System.currentTimeMillis() >= nextFetchAt && FETCHING.compareAndSet(false, true)) {
            SkysensClient.SCHEDULER.execute(() -> {
                boolean failed = false;
                try {
                    book = BazaarOrderBook.fetch();
                } catch (Exception e) {
                    failed = true;
                    LOGGER.warn("Minion costs: could not load the bazaar order book: {}", e.toString());
                } finally {
                    nextFetchAt = System.currentTimeMillis() + (failed ? RETRY_AFTER_ERROR_MS : BOOK_MAX_AGE_MS);
                    FETCHING.set(false);
                }
            });
        }
    }

    static boolean recipesLoading() {
        return MinionRecipeService.getInstance().isLoading();
    }

    static boolean recipesMissing() {
        return MinionRecipeService.getInstance().getRecipes().isEmpty();
    }

    static boolean pricesReady() {
        return book != null;
    }

    /** The cost of {@code tiers} of the minion {@code type} ({@code WHEAT}), or null while recipes or prices are loading. */
    static @Nullable Cost cost(String type, List<Integer> tiers, boolean instaBuy) {
        final MinionRecipes recipes = MinionRecipeService.getInstance().getRecipes();
        final BazaarOrderBook prices = book;
        if (recipes.isEmpty() || prices == null) {
            return null;
        }
        double coins = 0;
        final Set<String> unpriced = new TreeSet<>();
        for (final int tier : tiers) {
            final List<MinionRecipes.Material> materials = recipes.materials(type, tier);
            if (materials == null) {
                unpriced.add("recipe of " + pretty(type) + " " + tier);
                continue;
            }
            for (final MinionRecipes.Material material : materials) {
                final double price = price(prices, material.id(), instaBuy);
                if (price > 0) {
                    coins += price * material.amount();
                } else {
                    unpriced.add(pretty(material.id()));
                }
            }
        }
        return new Cost(coins, !unpriced.isEmpty(), unpriced);
    }

    private static double price(BazaarOrderBook book, String id, boolean instaBuy) {
        final BazaarOrderBook.Prices bazaar = book.findById(id);
        if (bazaar != null) {
            return instaBuy ? bazaar.lowestSellOffer() : bazaar.highestBuyOrder();
        }
        final OptionalDouble other = ItemPriceService.getInstance().getPriceById(id);
        return other.isPresent() ? other.getAsDouble() : 0;
    }

    /** {@code ENCHANTED_COBBLESTONE} -> {@code Enchanted Cobblestone}. */
    static String pretty(String id) {
        final StringBuilder out = new StringBuilder();
        for (final String word : id.toLowerCase(Locale.ROOT).split("[_:;]+")) {
            if (!word.isEmpty()) {
                if (!out.isEmpty()) {
                    out.append(' ');
                }
                out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    /** {@code 1.2M}, {@code >= 1.2M} for a partial cost, {@code ?} when nothing could be priced. */
    static String format(Cost cost) {
        if (!cost.partial()) {
            return Format.compact(cost.coins());
        }
        return cost.coins() > 0 ? "≥ " + Format.compact(cost.coins()) : "?";
    }

}
