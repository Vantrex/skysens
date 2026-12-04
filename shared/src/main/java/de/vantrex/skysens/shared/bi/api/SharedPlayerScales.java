package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * Answer of the public {@code GET /public/player-scales} (no login): the scales premium players share. Cached by the
 * backend and by HTTP ({@code ETag}, {@code Cache-Control}); only premium players are ever listed. Who is premium is
 * not public: a player learns their own status from the authenticated {@code GET /me} ({@link AccountDto}). Builds
 * before T057 also carried a {@code premium} list; clients ignore unknown fields and treat a missing list as empty.
 * <p>
 * Every listed player is in both maps. Builds before T058 only read {@code scales} (one uniform value per player,
 * {@link PlayerShape#uniformScale()}); newer builds use {@code shapes} and fall back to {@code scales} when a backend
 * before T058 sends no {@code shapes}.
 *
 * @param scales player UUID (with dashes, lowercase) to the uniform scale
 * @param shapes player UUID (with dashes, lowercase) to the shared per-axis shape (T058)
 */
public record SharedPlayerScales(Map<String, Float> scales, Map<String, PlayerShape> shapes) {
}
