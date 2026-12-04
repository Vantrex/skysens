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

    /** Whether every axis is a finite value in the allowed range. */
    public boolean isValid() {
        return PlayerScaleRequest.isValid(x) && PlayerScaleRequest.isValid(y) && PlayerScaleRequest.isValid(z);
    }

    /** Whether both shapes are equal within {@code epsilon} on every axis. */
    public boolean approximatelyEquals(PlayerShape other, float epsilon) {
        return Math.abs(x - other.x) < epsilon && Math.abs(y - other.y) < epsilon && Math.abs(z - other.z) < epsilon;
    }
}
