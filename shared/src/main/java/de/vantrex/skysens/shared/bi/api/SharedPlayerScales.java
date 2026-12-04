package de.vantrex.skysens.shared.bi.api;

import java.util.List;
import java.util.Map;

/**
 * Answer of the public {@code GET /public/player-scales} (no login): the scales premium players share, and who is
 * premium. Cached by the backend and by HTTP ({@code ETag}, {@code Cache-Control}); only premium players are ever
 * listed.
 *
 * @param scales  player UUID (with dashes, lowercase) to shared scale
 * @param premium UUIDs of all premium players, so a client can tell whether its own player is premium without
 *                logging in
 */
public record SharedPlayerScales(Map<String, Float> scales, List<String> premium) {
}
