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
     * Whether the picked quest takes a drop.
     * <ul>
     *   <li>While the player does Diana ({@code dropActivity} {@code Diana}) a Diana item (catalog or dug out) is always
     *       Diana's.</li>
     *   <li>The quest that ended a moment ago takes the drop (its boss drop).</li>
     *   <li>The running quest takes it while the player is slaying ({@code dropActivity} {@code Slayer}). While the player
     *       does Diana and the quest is being worked on at the same time (Revenant on the Hub), it takes the drop if the
     *       boss is up or the item is slayer-only loot of the quest ({@link SlayerQuestItems}); generic mob drops stay
     *       Diana's.</li>
     *   <li>A quest that only sits on the sidebar while the player digs Diana or mines doesn't take anything.</li>
     * </ul>
     *
     * @param dropActivity     {@code ProfitService.detectActivity()} when the drop arrived
     * @param questProgressing {@code SlayerTracker.isQuestProgressing()}
     * @param bossUp           {@code SlayerTracker.isBossSpawned()}
     * @param dianaItem        the item is in {@code DianaDropCatalog} or came from a "You dug out" line
     * @param slayerItem       the item is slayer-only loot of the quest's type
     */
    static boolean claims(Pick pick, @Nullable String dropActivity, boolean questProgressing, boolean bossUp,
                          boolean dianaItem, boolean slayerItem) {
        final boolean diana = ProfitService.DIANA.equals(dropActivity);
        if (pick == Pick.NONE || diana && dianaItem) {
            return false;
        }
        if (pick == Pick.PREVIOUS || ProfitService.SLAYER.equals(dropActivity)) {
            return true;
        }
        return diana && questProgressing && (bossUp || slayerItem);
    }

    private static long overlap(@Nullable Span span, long nowMs, long windowMs) {
        if (span == null) {
            return 0;
        }
        return Math.max(0, Math.min(nowMs, span.endMs()) - Math.max(nowMs - windowMs, span.startMs()));
    }

}
