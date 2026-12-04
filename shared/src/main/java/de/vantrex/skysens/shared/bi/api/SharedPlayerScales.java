package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * Answer of the public {@code GET /public/player-scales} (no login): the scales premium players share. Cached by the
 * backend and by HTTP ({@code ETag}, {@code Cache-Control}); only premium players are ever listed. Who is premium is
 * not public: a player learns their own status from the authenticated {@code GET /me} ({@link AccountDto}). Builds
 * before T057 also carried a {@code premium} list; clients ignore unknown fields and treat a missing list as empty.
 *
 * @param scales player UUID (with dashes, lowercase) to shared scale
 */
public record SharedPlayerScales(Map<String, Float> scales) {
}
