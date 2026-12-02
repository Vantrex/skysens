package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;

/**
 * Fired when a Crop Fever starts or ends (T038). {@code endedAtMs} is 0 on start. {@code complete} is false on an end
 * that was not announced ("GONE!" never came: island change, quit, timeout), the duration is then a guess.
 */
@Data
public final class CropFeverChangeEvent implements SkysensEvent {

    private final boolean active;
    private final long startedAtMs;
    private final long endedAtMs;
    private final boolean complete;

    public long durationMs() {
        return Math.max(0L, this.endedAtMs - this.startedAtMs);
    }

}
