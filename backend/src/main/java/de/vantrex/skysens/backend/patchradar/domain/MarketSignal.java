package de.vantrex.skysens.backend.patchradar.domain;

import java.util.Objects;

/**
 * What one line of a note says about one item's price.
 *
 * @param itemId     the item
 * @param direction  expected price move
 * @param confidence 0..1, how sure the rule is (alpha notes count less, they can still change)
 * @param reason     short human text of the rule, e.g. "no longer needed in a recipe"
 * @param line       index of the line in the note
 */
public record MarketSignal(String itemId, Direction direction, double confidence, String reason, int line) {

    public MarketSignal {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(reason, "reason");
    }
}
