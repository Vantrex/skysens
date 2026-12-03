package de.vantrex.skysens.client.skyblock.slayer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestProgressTest {

    // sidebar lines from the user's logs (2026-12-01), the progress line stayed at 2,090/10k for 8 days
    private static final List<String> STUCK = List.of("Slayer Quest", "Tarantula Broodfather V", " (2,090/10k) Combat XP");
    private static final List<String> NEXT_KILL = List.of("Slayer Quest", "Tarantula Broodfather V", " (2,190/10k) Combat XP");

    @Test
    void forgottenQuestOnTheSidebarIsNotProgressing() {
        final QuestProgress progress = new QuestProgress();
        progress.reset(); // quest seen on the sidebar only (joined with it running)
        for (long now = 1_000; now < 3_600_000; now += 1_000) {
            progress.onSidebar(STUCK, now);
            assertFalse(progress.isProgressing(true, false, now));
        }
    }

    @Test
    void firstReadingAfterJoinIsABaseline() {
        final QuestProgress progress = new QuestProgress();
        progress.onSidebar(STUCK, 1_000);
        progress.resetBaseline(); // rejoin
        progress.onSidebar(NEXT_KILL, 10_000);
        assertFalse(progress.isProgressing(true, false, 10_000));
    }

    @Test
    void progressLineChangeCountsForTwoMinutes() {
        final QuestProgress progress = new QuestProgress();
        progress.onSidebar(STUCK, 1_000);
        progress.onSidebar(NEXT_KILL, 5_000);
        assertTrue(progress.isProgressing(true, false, 5_000));
        assertTrue(progress.isProgressing(true, false, 5_000 + QuestProgress.WINDOW_MS));
        assertFalse(progress.isProgressing(true, false, 5_001 + QuestProgress.WINDOW_MS));
    }

    @Test
    void startMessageCountsAsProgress() {
        final QuestProgress progress = new QuestProgress();
        progress.onStartSeen(1_000);
        progress.onSidebar(STUCK, 2_000);
        assertTrue(progress.isProgressing(true, false, 60_000));
        assertFalse(progress.isProgressing(true, false, 1_001 + QuestProgress.WINDOW_MS));
    }

    @Test
    void bossUpIsAlwaysProgressing() {
        assertTrue(QuestProgress.isProgressing(true, true, 0, 999_999_999L));
        assertFalse(QuestProgress.isProgressing(false, true, 0, 1_000));
    }

    @Test
    void noQuestIsNeverProgressing() {
        assertFalse(QuestProgress.isProgressing(false, false, 1_000, 1_000));
    }

}
