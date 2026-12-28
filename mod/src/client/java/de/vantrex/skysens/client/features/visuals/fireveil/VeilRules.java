package de.vantrex.skysens.client.features.visuals.fireveil;

/**
 * What a Fire Veil looks like on the wire. The values are assumptions until they are checked against a capture
 * ({@link FireVeilCapture}); they are all here so a capture only has to change this file.
 */
final class VeilRules {

    /** The {@code maxSpeed} of a veil's flame packets; other server flames use other speeds. */
    static final float FLAME_SPEED = 0.55f;
    static final float FLAME_SPEED_EPSILON = 0.005f;
    /** Radius of the ring in blocks. */
    static final double RADIUS = 3.5;
    /** How far outside the ring a flame may be: positions of moving players differ between client and server. */
    static final double RADIUS_TOLERANCE = 1.5;
    /** How far below and above the caster's feet a flame may be. */
    static final double MAX_BELOW = 2.5;
    static final double MAX_ABOVE = 3.0;
    /** How long after the cast (own) or after last holding the wand (others) a veil can start or go on. */
    static final long LATCH_MS = 5_000L + 1_500L;
    /** A veil whose flames keep coming may outlive the latch up to this long. */
    static final long MAX_LATCH_MS = 10_000L;
    /** A veil is over after this long without a flame. */
    static final long FLAME_GAP_MS = 600L;

    private VeilRules() {
    }

}
