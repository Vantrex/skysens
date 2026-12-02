package de.vantrex.skysens.shared.bi.api;

/**
 * Aggregates of one group of events. Sums over no values are {@code null} (e.g. {@code coins} of MARK events).
 *
 * @param group      the group value: the type ({@code /stats/totals}) or the {@link StatsGroupBy} value
 *                   ({@code /stats/breakdown}); {@code null} for events without that value
 * @param count      number of events
 * @param amount     {@code SUM(amount)}
 * @param coins      {@code SUM(coins)}
 * @param durationMs {@code SUM(durationMs)}
 * @param coinsIn    sum of the positive {@code coins} (coins in), {@code null} if none
 * @param coinsOut   sum of the negative {@code coins} (coins out, a negative number), {@code null} if none
 */
public record StatRow(String group, Long count, Double amount, Double coins, Long durationMs, Double coinsIn,
        Double coinsOut) {
}
