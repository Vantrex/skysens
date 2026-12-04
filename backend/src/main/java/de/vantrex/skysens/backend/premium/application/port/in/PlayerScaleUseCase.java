package de.vantrex.skysens.backend.premium.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import java.time.Instant;

/** Shared player scales, see {@code docs/architecture/shared-player-scale.md}. */
public interface PlayerScaleUseCase {

    /** The list served to everyone and its {@code ETag} (a strong validator, quoted). */
    record Snapshot(SharedPlayerScales body, String etag, Instant builtAt) {
    }

    /** Shares the caller's scale. 400 for a value outside 0.1-3.0, 403 ({@code not_premium}) for other players. */
    void share(AuthenticatedPlayer caller, Float scale);

    /** Stops sharing the caller's scale. Allowed for everyone (a former premium player can clean up). */
    void clear(AuthenticatedPlayer caller);

    /** The public list of premium players' scales. */
    Snapshot shared();
}
