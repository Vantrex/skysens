package de.vantrex.skysens.client.features.chatfilter;

/**
 * Drops of one item added up: how many and what they are worth together. {@code name} is how the item is shown (in the
 * game a styled text component).
 */
record DropTally<N>(N name, long amount, double coins) {

    DropTally<N> plus(long moreAmount, double moreCoins) {
        return new DropTally<>(this.name, this.amount + moreAmount, this.coins + moreCoins);
    }

}
