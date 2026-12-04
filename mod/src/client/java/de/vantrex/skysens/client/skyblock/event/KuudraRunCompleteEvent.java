package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;

/**
 * Fired by {@code KuudraRunTracker} on "KUUDRA DOWN!" (T015). {@code tier} is 1-5, {@code durationMs} runs from the
 * sidebar showing Kuudra's Hollow to the message (so it includes the lobby wait). Format unverified in game.
 */
@Data
public final class KuudraRunCompleteEvent implements SkysensEvent {

    private final int tier;
    private final long durationMs;

}
