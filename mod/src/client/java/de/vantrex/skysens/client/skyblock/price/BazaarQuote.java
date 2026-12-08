package de.vantrex.skysens.client.skyblock.price;

/**
 * The two ways to sell on the bazaar, before tax: {@code instaSell} is what an instant sell gets (the top buy orders),
 * {@code sellOffer} is the price a new sell offer would ask to be first in line (the lowest current sell offer; the
 * 0.1 coin undercut is ignored). 0 means there are no orders on that side.
 */
public record BazaarQuote(double instaSell, double sellOffer) {
}
