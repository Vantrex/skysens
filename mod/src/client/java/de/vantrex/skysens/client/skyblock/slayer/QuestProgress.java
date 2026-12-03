package de.vantrex.skysens.client.skyblock.slayer;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Whether a running slayer quest is being worked on: the boss is up, the start message came or the sidebar's progress
 * line ("(2,090/10k) Combat XP") changed within {@link #WINDOW_MS}. A quest that was started and then forgotten keeps
 * its sidebar lines but never progresses, so it doesn't count. The first reading of the progress line (after joining,
 * an island change or a quest seen only on the sidebar) is a baseline, not progress. Pure apart from its own state,
 * unit tested; the caller passes the clock.
 */
final class QuestProgress {

    /** How long after the last progress the quest still counts as worked on. */
    static final long WINDOW_MS = 2 * 60_000L;
    static final Pattern PROGRESS_LINE = Pattern.compile("^\\([\\d,.kKmM]+/[\\d,.kKmM]+\\) .+$");

    private @Nullable String line;
    private volatile long lastProgressMs;

    /** The start message was seen: a fresh quest is being worked on. */
    void onStartSeen(long nowMs) {
        this.line = null;
        this.lastProgressMs = nowMs;
    }

    /** The quest ended, or the sidebar can't be trusted (join, island change): the next reading is a new baseline. */
    void resetBaseline() {
        this.line = null;
    }

    /** Forgets everything, e.g. when a quest is only seen on the sidebar. */
    void reset() {
        this.line = null;
        this.lastProgressMs = 0;
    }

    /** A sidebar reading; a changed progress line is progress. */
    void onSidebar(List<String> sidebar, long nowMs) {
        for (final String raw : sidebar) {
            final String text = raw.trim();
            if (PROGRESS_LINE.matcher(text).matches()) {
                if (this.line != null && !this.line.equals(text)) {
                    this.lastProgressMs = nowMs;
                }
                this.line = text;
                return;
            }
        }
    }

    boolean isProgressing(boolean questActive, boolean bossSpawned, long nowMs) {
        return isProgressing(questActive, bossSpawned, this.lastProgressMs, nowMs);
    }

    static boolean isProgressing(boolean questActive, boolean bossSpawned, long lastProgressMs, long nowMs) {
        if (!questActive) {
            return false;
        }
        return bossSpawned || lastProgressMs > 0 && nowMs >= lastProgressMs && nowMs - lastProgressMs <= WINDOW_MS;
    }

}
