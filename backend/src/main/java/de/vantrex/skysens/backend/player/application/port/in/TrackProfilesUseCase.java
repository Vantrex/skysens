package de.vantrex.skysens.backend.player.application.port.in;

import java.time.Instant;
import java.util.UUID;

/** Keeps the {@code profile} table up to date while events are ingested. */
public interface TrackProfilesUseCase {

    /**
     * Records that the player has events of the profile between {@code earliest} and {@code latest}: inserts the
     * profile or widens its first/last-seen times. {@code name} (from a {@code session.start} at {@code nameAt}) is
     * stored unless the profile already has a name and events newer than {@code nameAt}: the newest name wins, also
     * when an older queue segment is uploaded late. {@code name} {@code null} leaves the name as it is.
     */
    void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt);
}
