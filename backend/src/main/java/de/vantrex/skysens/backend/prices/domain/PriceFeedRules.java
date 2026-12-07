package de.vantrex.skysens.backend.prices.domain;

import java.util.Map;
import java.util.Optional;

/**
 * When a download may replace the copy that is served. A download that breaks any rule is dropped and the previous
 * copy stays (a broken or truncated source never replaces a good one).
 */
public final class PriceFeedRules {

    /** Longest item id accepted in the market map (Hypixel ids are far shorter). */
    public static final int MAX_ID_LENGTH = 128;

    private PriceFeedRules() {
    }

    /**
     * Why a market price map can't be used, or empty if it can: at least {@code minEntries} entries, every id
     * non-blank and at most {@link #MAX_ID_LENGTH} characters, every price a finite number that is not negative.
     */
    public static Optional<String> marketProblem(Map<String, Double> prices, int minEntries) {
        if (prices.size() < minEntries) {
            return Optional.of("only " + prices.size() + " prices, expected at least " + minEntries);
        }
        for (Map.Entry<String, Double> entry : prices.entrySet()) {
            String id = entry.getKey();
            if (id == null || id.isBlank() || id.length() > MAX_ID_LENGTH) {
                return Optional.of("an invalid item id");
            }
            Double price = entry.getValue();
            if (price == null || !Double.isFinite(price) || price < 0) {
                return Optional.of("an invalid price for " + id);
            }
        }
        return Optional.empty();
    }

    /** Why a catalog can't be used, or empty if it can: at least {@code minItems} items. */
    public static Optional<String> catalogProblem(int items, int minItems) {
        if (items < minItems) {
            return Optional.of("only " + items + " items, expected at least " + minItems);
        }
        return Optional.empty();
    }
}
