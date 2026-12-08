package de.vantrex.skysens.backend.patchradar.domain;

import java.util.Map;

/**
 * Hypixel's public bazaar at one moment, per product id.
 *
 * @param products product id -> its top prices and weekly volumes
 */
public record BazaarMarket(Map<String, Product> products) {

    public static final BazaarMarket EMPTY = new BazaarMarket(Map.of());

    public BazaarMarket {
        products = Map.copyOf(products);
    }

    /**
     * @param instaBuy       what buying now costs per unit: the lowest sell offer (0 = none)
     * @param instaSell      what selling now gets per unit: the highest buy order (0 = none)
     * @param buyMovingWeek  units bought in the last 7 days
     * @param sellMovingWeek units sold in the last 7 days
     */
    public record Product(double instaBuy, double instaSell, double buyMovingWeek, double sellMovingWeek) {

        /** Coins traded per week on the thinner side, at the insta-sell price. */
        public double weeklyCoins() {
            return Math.min(buyMovingWeek, sellMovingWeek) * instaSell;
        }
    }
}
