package de.vantrex.skysens.shared.bi.api;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Legacy uniform scale, remove after T060.
 * <p>
 * Mod builds before T058 only know one uniform player scale: they {@code PUT {"scale": s}} and read
 * {@code scales: {uuid: s}} from the public list. Backward compatibility is kept for a few versions; every conversion
 * between that format and the per-axis {@link PlayerShape} lives here, so it can be dropped in one step. The few call
 * sites that must remain elsewhere (DTO components {@code PlayerScaleRequest.scale} and
 * {@code SharedPlayerScales.scales}, the NOT NULL {@code shared_player_scale.scale} column) carry the same comment
 * "legacy uniform scale, remove after T060". Removing this class makes the compiler list them.
 * <p>
 * Usage tracking of the old format is T060, not here.
 */
public final class LegacyUniformScale {

    private LegacyUniformScale() {
    }

    /**
     * The single value an old client renders for {@code shape}: the geometric mean of the three axes (the uniform
     * scale with the same volume), kept within {@link PlayerScaleRequest#MIN_SCALE}-{@link PlayerScaleRequest#MAX_SCALE}.
     * A uniform shape gives its own value back.
     */
    public static float of(PlayerShape shape) {
        final double mean = Math.cbrt((double) shape.x() * shape.y() * shape.z());
        return (float) Math.clamp(mean, PlayerScaleRequest.MIN_SCALE, PlayerScaleRequest.MAX_SCALE);
    }

    /** The shape of an old uniform value: the same scale on every axis. */
    public static PlayerShape shape(float scale) {
        return new PlayerShape(scale, scale, scale);
    }

    /** A request as old builds send it (only {@code scale}). */
    public static PlayerScaleRequest request(Float scale) {
        return new PlayerScaleRequest(scale, null, null, null);
    }

    /** Whether {@code request} is in the old format: no axis given. */
    static boolean isLegacy(PlayerScaleRequest request) {
        return request.x() == null && request.y() == null && request.z() == null;
    }

    /** Validation of an old-format request: {@code scale} in range. */
    static boolean isValid(PlayerScaleRequest request) {
        return PlayerScaleRequest.isValid(request.scale());
    }

    /** The shape of a valid old-format request. */
    static PlayerShape shape(PlayerScaleRequest request) {
        return shape(request.scale());
    }

    /** Backend: the {@code scales} map of the public list for old clients, in the order of {@code shapes}. */
    public static Map<String, Float> scales(Map<String, PlayerShape> shapes) {
        Map<String, Float> scales = new LinkedHashMap<>();
        shapes.forEach((player, shape) -> scales.put(player, of(shape)));
        return scales;
    }

    /**
     * Mod: the shapes of a list from an old backend that sends only {@code scales} (uniform), for players not in
     * {@code shapes}. Values outside the allowed range are skipped.
     */
    public static Map<String, PlayerShape> missingShapes(SharedPlayerScales list) {
        Map<String, PlayerShape> missing = new LinkedHashMap<>();
        if (list.scales() == null) {
            return missing;
        }
        list.scales().forEach((player, scale) -> {
            if (player != null && (list.shapes() == null || !list.shapes().containsKey(player))
                    && PlayerScaleRequest.isValid(scale)) {
                missing.put(player, shape(scale));
            }
        });
        return missing;
    }
}
