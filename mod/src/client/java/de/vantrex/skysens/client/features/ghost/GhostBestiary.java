package de.vantrex.skysens.client.features.ghost;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Ghost line of the tab list's "Bestiary:" widget (T028), as SkyHanni's {@code GhostTracker} reads it (not in the
 * user's logs; tab lines are never logged): " Ghost 13: 1,234/5,000", or " Ghost 25: MAX" once maxed. Pure.
 */
public final class GhostBestiary {

    /** No Ghost line in the tab list (widget off, or another bestiary family shown). */
    public static final long ABSENT = -1;
    /** The Ghost bestiary is maxed: the widget shows no kill count any more. */
    public static final long MAX = -2;

    private static final Pattern KILLS = Pattern.compile("^Ghost (?:\\d+|[IVXLC]+): ([\\d,.]+)/[\\d,.kKmM]+$");
    private static final Pattern MAXED = Pattern.compile("^Ghost (?:\\d+|[IVXLC]+): MAX$");

    private GhostBestiary() {
    }

    /** The Ghost kill count shown in the tab lines (trimmed, colour codes stripped), or {@link #ABSENT} / {@link #MAX}. */
    public static long kills(@NotNull List<String> tabLines) {
        for (final String line : tabLines) {
            final String trimmed = line.trim();
            final Matcher kills = KILLS.matcher(trimmed);
            if (kills.matches()) {
                return Long.parseLong(kills.group(1).replace(",", "").replace(".", ""));
            }
            if (MAXED.matcher(trimmed).matches()) {
                return MAX;
            }
        }
        return ABSENT;
    }

}
