package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.function.BiFunction;

/**
 * What an accepted visitor offer was worth (T028): item rewards at market price minus the required items at market
 * price. Copper and Bits are counted, not valued (user decision). Without the offer seen in the visitor's menu the
 * cost is unknown ({@code costKnown} false, counted as 0). Pure; {@code price} gives the value of N x a named item.
 */
public record VisitorValue(double revenue, double cost, boolean costKnown, int unpriced, long copper, long bits) {

    public static @NotNull VisitorValue of(@NotNull RewardBlock block, @Nullable VisitorOffer offer,
                                           @NotNull BiFunction<String, Integer, OptionalDouble> price) {
        double revenue = 0;
        int unpriced = 0;
        long copper = 0;
        long bits = 0;
        for (final RewardLine reward : block.rewards()) {
            switch (reward) {
                case RewardLine.Item item -> {
                    final OptionalDouble value = price.apply(item.name(), item.amount());
                    if (value.isPresent()) {
                        revenue += value.getAsDouble();
                    } else {
                        unpriced++;
                    }
                }
                case RewardLine.Copper c -> copper += c.amount();
                case RewardLine.Bits b -> bits += b.amount();
                default -> {
                }
            }
        }
        double cost = 0;
        boolean costKnown = offer != null;
        if (offer != null) {
            for (final RewardLine.Item item : offer.required()) {
                final OptionalDouble value = price.apply(item.name(), item.amount());
                if (value.isPresent()) {
                    cost += value.getAsDouble();
                } else {
                    costKnown = false;
                }
            }
        }
        return new VisitorValue(revenue, cost, costKnown, unpriced, copper, bits);
    }

    public double profit() {
        return this.revenue - this.cost;
    }

}
