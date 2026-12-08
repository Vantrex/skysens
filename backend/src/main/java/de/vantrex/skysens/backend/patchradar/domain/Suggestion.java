package de.vantrex.skysens.backend.patchradar.domain;

import java.util.Objects;

/**
 * An order idea for one item of a patch note. Only a suggestion: the player decides and places every order.
 *
 * @param itemId      the bazaar product
 * @param direction   expected price move
 * @param confidence  0..1
 * @param action      what to do now
 * @param price       the price per unit to use for {@code action}
 * @param instaBuy    lowest sell offer now
 * @param instaSell   highest buy order now
 * @param weeklyCoins coins traded per week on the thinner side
 * @param reason      the rule's text
 * @param line        index of the line that gave the strongest signal
 */
public record Suggestion(String itemId, Direction direction, double confidence, Action action, double price,
        double instaBuy, double instaSell, double weeklyCoins, String reason, int line) {

    public Suggestion {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(reason, "reason");
    }

    /** The order idea. Names are sent to the mod. */
    public enum Action {
        /** Expect a rise: place a buy order just above the highest one. */
        BUY_ORDER,
        /** Expect a fall, spread small: sell now into the highest buy order. */
        INSTA_SELL,
        /** Expect a fall, spread wide: list a sell offer just below the lowest one. */
        SELL_OFFER
    }
}
