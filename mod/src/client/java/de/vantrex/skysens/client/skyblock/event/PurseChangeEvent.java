package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code CoinsTracker} for every attributed purse change, the same as its {@code coins.change} BI event
 * (T028): {@code reason} is a {@code CoinReasons} value, {@code coins} the signed change. Trackers that earn coins
 * without a chat line of their own (ghost kills) read their part here. Client thread.
 */
@Data
public final class PurseChangeEvent implements SkysensEvent {

    private final @NotNull String reason;
    private final double coins;

}
