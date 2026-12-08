package de.vantrex.skysens.backend.progress.application.port.in;

import de.vantrex.skysens.backend.progress.domain.HypixelFetch;
import java.util.UUID;

/**
 * Keyed Hypixel requests for other features (networth's API view), synchronous and on the same request budget as
 * collections and minions: one shared {@code HypixelGate}, so the key's share and the pauses after 429, 403 and errors
 * hold for every caller together. Each call costs at most one request; nothing is queued, cached or stored here.
 */
public interface FetchHypixelDataUseCase {

    /** {@code GET /v2/skyblock/profiles?uuid=<player>}: every profile the player is in, with all members' data. */
    HypixelFetch profiles(UUID player);

    /** {@code GET /v2/skyblock/museum?profile=<profileId>}: the museum of every member of the profile. */
    HypixelFetch museum(UUID profileId);
}
