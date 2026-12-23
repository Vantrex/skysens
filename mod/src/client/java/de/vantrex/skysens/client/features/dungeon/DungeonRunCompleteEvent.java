package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A dungeon run was completed, fired once per run by the {@link de.vantrex.skysens.client.features.dungeon.DungeonRunDetector}. */
@Data
public final class DungeonRunCompleteEvent implements SkysensEvent {
    /** "M7", "F5". */
    private final @NotNull String floor;
    private final long seconds;
    private final int score;
    /** "S+", "S", "A", ... */
    private final @NotNull String rank;
    /** Own deaths since entering the floor. */
    private final int deaths;
    /** Real time and server ticks from the run start to the summary, null if the start was missed or no ticks came. */
    private final @Nullable LagMeasurement lag;

    /** The run's time without the time lost to lag, in milliseconds; the run time itself if {@link #lag} is null. */
    public long lagFreeMillis() {
        final long millis = this.seconds * 1000L;
        return this.lag == null ? millis : Math.max(0L, millis - this.lag.lostMillis());
    }
}
