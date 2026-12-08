package de.vantrex.skysens.backend.patchradar.domain;

/** Fixed rules of the patch radar. */
public final class PatchRadarRules {

    /** The forum account that posts patch notes; every other author is a player's thread and ignored. */
    public static final String OFFICIAL_AUTHOR = "Hypixel Team";

    /** Thread links the backend follows: hypixel.net threads only, so a feed can't make it fetch anything else. */
    public static final String THREAD_URL_PREFIX = "https://hypixel.net/threads/";

    /** Longest line text kept; longer lines are cut. */
    public static final int MAX_LINE_LENGTH = 1000;

    /** Most lines kept per note. */
    public static final int MAX_LINES = 500;

    private PatchRadarRules() {
    }

    /** Whether the backend may fetch {@code url} as a thread page. */
    public static boolean threadUrl(String url) {
        return url != null && url.startsWith(THREAD_URL_PREFIX) && url.indexOf('?') < 0 && url.indexOf('#') < 0
                && url.length() <= 500;
    }
}
