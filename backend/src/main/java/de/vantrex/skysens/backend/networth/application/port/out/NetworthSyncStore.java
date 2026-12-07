package de.vantrex.skysens.backend.networth.application.port.out;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.domain.SyncState;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The sync state of the item sets ({@code networth_sync}). */
public interface NetworthSyncStore {

    /** The state of the player on the profile, {@link SyncState#NONE} if there is none. */
    SyncState find(UUID player, UUID profile);

    /** The stored states of the owners on the profile; owners without one are missing. */
    Map<UUID, SyncState> find(List<UUID> owners, UUID profile);

    /** Inserts or replaces the state. */
    void save(UUID player, UUID profile, SyncState state);

    /** Deletes the player's states of the profile filter. */
    void delete(UUID player, ProfileFilter filter);
}
