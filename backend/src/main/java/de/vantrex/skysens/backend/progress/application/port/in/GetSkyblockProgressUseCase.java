package de.vantrex.skysens.backend.progress.application.port.in;

import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import java.util.UUID;

/** {@code GET /me/skyblock/progress}: the caller's collections and crafted minions from the Hypixel API. */
public interface GetSkyblockProgressUseCase {

    /**
     * What the backend has for {@code player} now; queues a Hypixel fetch when that is older than the refresh interval.
     * Never waits for Hypixel.
     *
     * @param player    the logged-in player; the only player whose data is ever fetched
     * @param profileId the profile to show, or {@code null} for the one selected in game
     * @throws de.vantrex.skysens.backend.common.error.ApiException 404 when the fetched data has no such profile,
     *                                                              429 when the player asks too often or the queue is
     *                                                              full
     */
    SkyblockProgressDto progress(UUID player, UUID profileId);
}
