package de.vantrex.skysens.client.skyblock.fishing;

/**
 * Whether the player is fishing right now, for attributing drops: every fishing chat line (a sea creature, a treasure,
 * a trophy fish, a fillet) keeps the activity alive for {@link #WINDOW_MS}. While it is alive,
 * {@code ProfitService.detectActivity()} reports "Fishing", so the drops and "[Sacks]" summaries that arrive in that
 * time (sea creature loot included) are booked as fishing profit. Thread-safe, the clock is passed in by the callers
 * that need a fixed time.
 */
public final class FishingActivity {

    /**
     * How long after the last fishing line drops still belong to fishing: a sack summary comes a moment after its (up
     * to 30 s) window, and sea creature loot (Lord Jawbus, Thunder, ...) arrives after the fight, not with the catch.
     */
    public static final long WINDOW_MS = 120_000L;

    private static volatile long lastMs;

    private FishingActivity() {
    }

    /** A fishing line was just seen. */
    public static void touch() {
        touch(System.currentTimeMillis());
    }

    public static void touch(long nowMs) {
        lastMs = nowMs;
    }

    public static boolean isActive() {
        return isActive(System.currentTimeMillis());
    }

    public static boolean isActive(long nowMs) {
        final long last = lastMs;
        return last != 0 && nowMs - last >= 0 && nowMs - last <= WINDOW_MS;
    }

    /** Forgets the last fishing line, e.g. after leaving SkyBlock or in tests. */
    public static void reset() {
        lastMs = 0;
    }

}
