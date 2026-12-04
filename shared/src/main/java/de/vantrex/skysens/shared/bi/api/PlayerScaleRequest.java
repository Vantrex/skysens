package de.vantrex.skysens.shared.bi.api;

/**
 * Body of {@code PUT /me/player-scale}: the shape the caller shares, {@code x}, {@code y} and {@code z} each between
 * {@link #MIN_SCALE} and {@link #MAX_SCALE} (the range of the mod's player scale sliders). Only premium players may
 * share. All three axes are required, except in the old format ({@link LegacyUniformScale}).
 *
 * @param scale legacy uniform scale, remove after T060: what builds before T058 send instead of the axes; builds since
 *              T058 send {@link LegacyUniformScale#of} (geometric mean) here too, so a backend before T058 accepts the request. Ignored when axes are given
 * @param x     final width scale
 * @param y     final height scale
 * @param z     final depth scale
 */
public record PlayerScaleRequest(Float scale, Float x, Float y, Float z) {

    public static final float MIN_SCALE = 0.1f;
    public static final float MAX_SCALE = 3f;

    /** The request for {@code shape}. */
    public static PlayerScaleRequest of(PlayerShape shape) {
        // legacy uniform scale, remove after T060
        return new PlayerScaleRequest(LegacyUniformScale.of(shape), shape.x(), shape.y(), shape.z());
    }

    /** Whether {@code scale} is a finite value in the allowed range. */
    public static boolean isValid(Float scale) {
        return scale != null && Float.isFinite(scale) && scale >= MIN_SCALE && scale <= MAX_SCALE;
    }

    /** Valid: all three axes in range (or a valid old-format request). */
    public boolean inRange() {
        if (LegacyUniformScale.isLegacy(this)) { // legacy uniform scale, remove after T060
            return LegacyUniformScale.isValid(this);
        }
        return isValid(x) && isValid(y) && isValid(z);
    }

    /** Whether this is the format of builds before T058 (only {@code scale}); legacy uniform scale, remove after T060. */
    public boolean usesLegacyFormat() {
        return LegacyUniformScale.isLegacy(this);
    }

    /** The shared shape. Only for a {@linkplain #inRange() valid} request. */
    public PlayerShape shape() {
        if (!inRange()) {
            throw new IllegalStateException("invalid player scale request: " + this);
        }
        if (LegacyUniformScale.isLegacy(this)) { // legacy uniform scale, remove after T060
            return LegacyUniformScale.shape(this);
        }
        return new PlayerShape(x, y, z);
    }
}
