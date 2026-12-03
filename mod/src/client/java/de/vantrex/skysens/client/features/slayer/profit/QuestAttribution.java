package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which slayer quest a drop belongs to. Pure logic, unit tested.
 * <p>
 * A chat drop ({@code windowMs} 0) happened just now: it belongs to the running quest, or to the quest that ended
 * a moment ago (the boss drop line can arrive right after "SLAYER QUEST COMPLETE!"). A "[Sacks]" summary sums up the
 * last {@code windowMs}: it belongs to the quest that covers most of that window, and only if that is at least half of
 * it, so a summary that is mostly something else is not slayer loot. With back to back quests (auto-slayer) the window
 * often spans both and the larger part wins.
 */
final class QuestAttribution {

    /** A chat drop this long after a quest ended still belongs to it. */
    static final long CHAT_GRACE_MS = 3_000;
    /** A quest that is still running. */
    static final long OPEN = Long.MAX_VALUE;

    /** Which quest, or none. */
    enum Pick { CURRENT, PREVIOUS, NONE }

    /** The time a quest ran: {@code endMs} is {@link #OPEN} while it is running. */
    record Span(long startMs, long endMs) {
    }

    private QuestAttribution() {
    }

    static Pick pick(@Nullable Span current, @Nullable Span previous, long nowMs, long windowMs) {
        if (windowMs <= 0) {
            if (current != null && nowMs >= current.startMs() && nowMs <= current.endMs()) {
                return Pick.CURRENT;
            }
            if (previous != null && nowMs >= previous.startMs() && nowMs - previous.endMs() <= CHAT_GRACE_MS) {
                return Pick.PREVIOUS;
            }
            return Pick.NONE;
        }
        final long currentOverlap = overlap(current, nowMs, windowMs);
        final long previousOverlap = overlap(previous, nowMs, windowMs);
        final boolean currentWins = currentOverlap >= previousOverlap;
        final long best = currentWins ? currentOverlap : previousOverlap;
        if (best <= 0 || best * 2 < windowMs) {
            return Pick.NONE;
        }
        return currentWins ? Pick.CURRENT : Pick.PREVIOUS;
    }

    /**
     * Whether the picked quest takes a drop. The quest that ended a moment ago always does (its boss drop). The running
     * quest only does while the player is slaying, i.e. the drop's activity ({@code ProfitService.detectActivity()} when
     * it arrived) is {@code Slayer}: a quest that only sits on the sidebar while the player digs Diana or mines doesn't
     * take their drops.
     */
    static boolean claims(Pick pick, @Nullable String dropActivity) {
        return switch (pick) {
            case PREVIOUS -> true;
            case CURRENT -> ProfitService.SLAYER.equals(dropActivity);
            case NONE -> false;
        };
    }

    private static long overlap(@Nullable Span span, long nowMs, long windowMs) {
        if (span == null) {
            return 0;
        }
        return Math.max(0, Math.min(nowMs, span.endMs()) - Math.max(nowMs - windowMs, span.startMs()));
    }

}
