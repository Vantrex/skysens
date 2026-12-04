package de.vantrex.skysens.shared.bi.api;

/**
 * Body of {@code PUT /me/player-scale}: the scale the caller shares, between {@link #MIN_SCALE} and
 * {@link #MAX_SCALE} (the range of the mod's player scale sliders). Only premium players may share.
 *
 * @param scale the caller's own player scale
 */
public record PlayerScaleRequest(Float scale) {

    public static final float MIN_SCALE = 0.1f;
    public static final float MAX_SCALE = 3f;

    /** Whether {@code scale} is a finite value in the allowed range. */
    public static boolean isValid(Float scale) {
        return scale != null && Float.isFinite(scale) && scale >= MIN_SCALE && scale <= MAX_SCALE;
    }
}
