package de.vantrex.skysens.backend.player.application.port.in;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.UUID;

/** {@code DELETE /me/data}: deletes a player's data on request. */
public interface DeletePlayerDataUseCase {

    /**
     * Deletes the player's events (all, one profile, or with {@link ProfileFilter.Unknown} those without a profile)
     * and the matching profile rows, in one transaction. One profile includes the events without a profile that belong
     * to it (a {@code session.start} recorded before the profile was known), so nothing of its sessions stays behind.
     * {@code Unknown} deletes every event without a profile, also those of sessions that later knew their profile. The
     * player row stays (it is the login record). The co-op share grants the player gave are deleted too (all, or that
     * profile's); grants other members gave the player are theirs and stay. The stored Hypixel fetch of collections
     * and minions is deleted with all or one profile (it is one row for all profiles).
     *
     * @return the number of deleted events
     */
    long deleteData(UUID player, ProfileFilter filter);
}
