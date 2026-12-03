package de.vantrex.skysens.client.skyblock.diana;

/**
 * How long a Diana chat line ({@link DianaLineParser#isActivityLine}) keeps the player "doing Diana" on the Hub, even if
 * the spade or the ritual check of {@link DianaTracker} fails. Pure, unit tested.
 */
public final class DianaChatWindow {

    /**
     * Five minutes after the last line. In the Diana sessions of 2026-12-01/02, 99.7% of the gaps between such lines
     * were shorter (median 15 s, 99th percentile 145 s).
     */
    public static final long WINDOW_MS = 5 * 60_000L;

    private DianaChatWindow() {
    }

    /**
     * Only on the Hub (an unknown location doesn't count) and within {@link #WINDOW_MS} of the last line.
     *
     * @param lastLineAtMs when the last Diana line came, 0 if none
     */
    public static boolean isActive(boolean onHub, long lastLineAtMs, long nowMs) {
        return onHub && lastLineAtMs > 0 && nowMs >= lastLineAtMs && nowMs - lastLineAtMs <= WINDOW_MS;
    }

}
