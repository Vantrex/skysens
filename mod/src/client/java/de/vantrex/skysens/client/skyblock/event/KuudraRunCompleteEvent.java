package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement;
import lombok.Data;
import org.jetbrains.annotations.Nullable;

/**
 * Fired by {@code KuudraRunTracker} on "KUUDRA DOWN!" (T015). {@code tier} is 1-5, {@code durationMs} runs from the
 * sidebar showing Kuudra's Hollow to the message (so it includes the lobby wait). Format unverified in game.
 */
@Data
public final class KuudraRunCompleteEvent implements SkysensEvent {

    private final int tier;
    private final long durationMs;
    /** Real time and server ticks of the run (from Elle's start line, else from the tier showing), null if unknown. */
    private final @Nullable LagMeasurement lag;

}
