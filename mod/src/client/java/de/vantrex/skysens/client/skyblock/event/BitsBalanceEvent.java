package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;

/**
 * Fired by {@code BitsMotesTracker} when a Bits balance reading is worth recording: the first reading after joining,
 * an island or profile change, and a changed value at most once a minute (T018). Client thread.
 */
@Data
public final class BitsBalanceEvent implements SkysensEvent {

    private final long balance;

}
