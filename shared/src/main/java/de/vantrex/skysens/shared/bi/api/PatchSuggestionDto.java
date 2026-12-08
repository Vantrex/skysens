package de.vantrex.skysens.shared.bi.api;

/**
 * An order suggestion for an item a patch note names (T087). Only a suggestion: the player decides and places every
 * order; nothing is automated.
 *
 * @param item        bazaar product id
 * @param direction   {@code UP} or {@code DOWN}: the expected price move
 * @param confidence  0..1
 * @param action      {@code BUY_ORDER}, {@code INSTA_SELL} or {@code SELL_OFFER}
 * @param price       price per unit for {@code action}, from the bazaar when the answer was built
 * @param instaBuy    lowest sell offer then
 * @param instaSell   highest buy order then
 * @param weeklyCoins coins traded per week on the thinner side (liquidity)
 * @param reason      why, e.g. "no longer needed"
 * @param line        index of the note's line that gave it ({@link PatchNoteDto#lines()})
 */
public record PatchSuggestionDto(String item, String direction, double confidence, String action, double price,
        double instaBuy, double instaSell, double weeklyCoins, String reason, int line) {
}
