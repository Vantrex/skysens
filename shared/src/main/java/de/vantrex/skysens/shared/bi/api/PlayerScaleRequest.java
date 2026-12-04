package de.vantrex.skysens.shared.bi.api;

/**
 * Body of {@code PUT /me/player-scale}: the shape the caller shares. Only premium players may share.
 * <ul>
 *     <li>Builds before T058 send only {@code scale}: the same scale on every axis.</li>
 *     <li>Builds since T058 send {@code x}, {@code y} and {@code z} (each between {@link #MIN_SCALE} and
 *     {@link #MAX_SCALE}, the range of the mod's player scale sliders), plus {@code scale} = {@code y} so that a
 *     backend before T058 still accepts the request. With the axes present, {@code scale} is ignored.</li>
 * </ul>
 * Either all three axes or none: anything else is invalid.
 *
 * @param scale uniform scale, used when no axis is given
 * @param x     final width scale
 * @param y     final height scale
 * @param z     final depth scale
 */
public record PlayerScaleRequest(Float scale, Float x, Float y, Float z) {

    public static final float MIN_SCALE = 0.1f;
    public static final float MAX_SCALE = 3f;

    /** A request with only the uniform {@code scale}, as builds before T058 send it. */
    public static PlayerScaleRequest uniform(Float scale) {
        return new PlayerScaleRequest(scale, null, null, null);
    }

    /** The request for {@code shape}, with {@code scale} = {@link PlayerShape#uniformScale()} for older backends. */
    public static PlayerScaleRequest of(PlayerShape shape) {
        return new PlayerScaleRequest(shape.uniformScale(), shape.x(), shape.y(), shape.z());
    }

    /** Whether {@code scale} is a finite value in the allowed range. */
    public static boolean isValid(Float scale) {
        return scale != null && Float.isFinite(scale) && scale >= MIN_SCALE && scale <= MAX_SCALE;
    }

    /** Whether the request names all three axes (a T058 client) rather than only a uniform scale. */
    public boolean hasAxes() {
        return x != null || y != null || z != null;
    }

    /** Valid: either all three axes in range, or no axis and a uniform {@code scale} in range. */
    public boolean isValid() {
        return hasAxes() ? isValid(x) && isValid(y) && isValid(z) : isValid(scale);
    }

    /** The shared shape. Only for a {@linkplain #isValid() valid} request. */
    public PlayerShape shape() {
        if (!isValid()) {
            throw new IllegalStateException("invalid player scale request: " + this);
        }
        return hasAxes() ? new PlayerShape(x, y, z) : PlayerShape.uniform(scale);
    }
}
