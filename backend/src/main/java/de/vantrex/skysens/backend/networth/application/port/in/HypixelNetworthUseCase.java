package de.vantrex.skysens.backend.networth.application.port.in;

import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import java.util.UUID;

/**
 * {@code GET /networth/hypixel} (T085): the networth of a profile computed now from the Hypixel profile API, kept in
 * memory for a short time and never stored, see {@code docs/architecture/networth.md#networth-api-view-t085}.
 */
public interface HypixelNetworthUseCase {

    /**
     * The values if they are in memory, else starts computing them and answers {@code PENDING}. Never waits for
     * Hypixel.
     *
     * @param player    the logged-in player; only their own profiles ({@code /v2/skyblock/profiles?uuid=<player>})
     * @param profileId the profile
     * @throws de.vantrex.skysens.backend.common.error.ApiException 429 when the player asks too often
     */
    NetworthApiResponse networth(UUID player, UUID profileId);

    /** Part of {@code DELETE /me/data}: drops what is in memory for profiles the player is a member of. */
    void forget(UUID player);
}
