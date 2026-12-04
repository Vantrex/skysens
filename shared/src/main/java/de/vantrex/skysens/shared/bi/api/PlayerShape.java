package de.vantrex.skysens.shared.bi.api;

/**
 * A shared player shape (T058): the final scale per axis of the player model, in the model's own frame
 * ({@code x} across the shoulders, {@code y} up, {@code z} front to back). Each axis is between
 * {@link PlayerScaleRequest#MIN_SCALE} and {@link PlayerScaleRequest#MAX_SCALE}.
 *
 * @param x width
 * @param y height
 * @param z depth
 */
public record PlayerShape(float x, float y, float z) {

    /** The same scale on every axis (what builds before T058 share and render). */
    public static PlayerShape uniform(float scale) {
        return new PlayerShape(scale, scale, scale);
    }

    /** Whether every axis is a finite value in the allowed range. */
    public boolean isValid() {
        return PlayerScaleRequest.isValid(x) && PlayerScaleRequest.isValid(y) && PlayerScaleRequest.isValid(z);
    }

    /**
     * The single scale for clients that only know a uniform scale (the {@code scale} of the request and the
     * {@code scales} of the public list): the height, so such a player is as tall for everyone, and name tags sit
     * at the same height.
     */
    public float uniformScale() {
        return y;
    }

    /** Whether both shapes are equal within {@code epsilon} on every axis. */
    public boolean approximatelyEquals(PlayerShape other, float epsilon) {
        return Math.abs(x - other.x) < epsilon && Math.abs(y - other.y) < epsilon && Math.abs(z - other.z) < epsilon;
    }
}
