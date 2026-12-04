package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;

/** Same as {@link BitsBalanceEvent}, for the Rift's Motes (T018). */
@Data
public final class MotesBalanceEvent implements SkysensEvent {

    private final long balance;

}
