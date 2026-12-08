package de.vantrex.skysens.backend.patchradar.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Turns a note's {@link MarketSignal}s into order suggestions with the current bazaar. Only bazaar products with both
 * sides priced and at least {@code minWeeklyCoins} traded per week on the thinner side (liquid enough to get in and
 * out); auction items and thin products get none.
 *
 * <ul>
 *     <li>Up: a buy order one tenth of a coin above the highest buy order.</li>
 *     <li>Down: sell now (insta-sell into the highest buy order) when the spread is at most {@link #WIDE_SPREAD}
 *     of the insta-buy price, else a sell offer one tenth below the lowest sell offer.</li>
 * </ul>
 */
public final class Suggestions {

    static final double WIDE_SPREAD = 0.05;
    static final double TICK = 0.1;

    private Suggestions() {
    }

    /** Most confident first. */
    public static List<Suggestion> of(List<MarketSignal> signals, BazaarMarket market, double minWeeklyCoins) {
        List<Suggestion> out = new ArrayList<>();
        for (MarketSignal signal : signals) {
            BazaarMarket.Product product = market.products().get(signal.itemId());
            if (product == null || product.instaBuy() <= 0 || product.instaSell() <= 0
                    || product.weeklyCoins() < minWeeklyCoins) {
                continue;
            }
            Suggestion.Action action;
            double price;
            if (signal.direction() == Direction.UP) {
                action = Suggestion.Action.BUY_ORDER;
                price = round(product.instaSell() + TICK);
            } else if ((product.instaBuy() - product.instaSell()) / product.instaBuy() <= WIDE_SPREAD) {
                action = Suggestion.Action.INSTA_SELL;
                price = round(product.instaSell());
            } else {
                action = Suggestion.Action.SELL_OFFER;
                price = round(Math.max(product.instaSell(), product.instaBuy() - TICK));
            }
            out.add(new Suggestion(signal.itemId(), signal.direction(), signal.confidence(), action, price,
                    product.instaBuy(), product.instaSell(), Math.round(product.weeklyCoins()), signal.reason(),
                    signal.line()));
        }
        out.sort(Comparator.comparingDouble(Suggestion::confidence).reversed()
                .thenComparing(Suggestion::itemId));
        return out;
    }

    private static double round(double price) {
        return Math.round(price * 10) / 10.0;
    }
}
