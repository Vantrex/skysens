package de.vantrex.skysens.client.features.macro;

/** Fixed macro timings. Deliberately not config options. */
public final class MacroConstants {

    /** Second press of a double tap must come within this window. */
    public static final long DOUBLE_TAP_MS = 250;
    /** A key held at least this long counts as a long hold. */
    public static final long LONG_HOLD_MS = 450;
    /** Minimum gap between two macro-sent commands/messages. */
    public static final long GLOBAL_RATE_LIMIT_MS = 500;
    /** Sliding window for server-bound macro presses: at most {@link #PRESS_WINDOW_MAX} per this long. */
    public static final long PRESS_WINDOW_MS = 2_000;
    /** Server-bound macro presses (sent or queued) allowed per {@link #PRESS_WINDOW_MS}. */
    public static final int PRESS_WINDOW_MAX = 3;
    /** Minimum gap before the transfer queue sends a held command, after any macro send. */
    public static final long QUEUE_SEND_GAP_MS = 1_200;
    /** How long a sent transfer-limited command holds the queue when neither a transfer nor a refusal follows. */
    public static final long TRANSFER_IN_FLIGHT_TIMEOUT_MS = 5_000;
    /** A held command is dropped when the queue sent nothing for this long since it was queued. */
    public static final long HELD_MAX_AGE_MS = 10_000;
    /** At most this many commands wait for the transfer cooldown at once. */
    public static final int MAX_HELD = 3;
    /** Minimum gap between two "several branches matched" warnings for the same key. */
    public static final long WARNING_THROTTLE_MS = 10_000;

    private MacroConstants() {
    }

}
