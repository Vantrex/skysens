package de.vantrex.skysens.client.skyblock.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T014. Lines from SkyHanni's SkillApi.kt (REGEX-TEST lines) and SkillProgress.kt, NOT captured in game: unverified in game. */
class SkillLineParserTest {

    @Test
    void xpGainInsideActionBar() {
        final var gain = SkillLineParser.parseXpGain("500/500❤     +10.5 Farming (1,234.5/5,000)     300/300✎ Mana");
        assertNotNull(gain);
        assertEquals("FARMING", gain.skill());
        assertEquals(10.5, gain.amount());
        assertEquals("1,234.5/5,000", gain.progress());
    }

    @Test
    void xpGainWithPercentAndTwoWordSkill() {
        final var gain = SkillLineParser.parseXpGain("+1,200 Runecrafting (12.34%)");
        assertNotNull(gain);
        assertEquals("RUNECRAFTING", gain.skill());
        assertEquals(1200, gain.amount());
    }

    @Test
    void skyHanniTestLines() {
        // SkillApi.kt REGEX-TEST lines
        assertEquals(1.1, SkillLineParser.parseXpGain("+1.1 Mining (48.39%)").amount());
        assertEquals("FORAGING", SkillLineParser.parseXpGain("+6.3 Foraging (24/750)").skill());
        assertEquals("5,183,244/0", SkillLineParser.parseXpGain("+207.2 Hunting (5,183,244/0)").progress());
        assertEquals("22,922/75k", SkillLineParser.parseXpGain("+5 Mining (22,922/75k)").progress());
    }

    @Test
    void nonXpActionBarsAreIgnored() {
        assertNull(SkillLineParser.parseXpGain("500/500❤     300/300✎ Mana"));
        assertNull(SkillLineParser.parseXpGain("+15 Defense"));
        assertNull(SkillLineParser.parseXpGain("+0 Farming (1/2)"));
    }

    @Test
    void levelUp() {
        final var up = SkillLineParser.parseLevelUp("  SKILL LEVEL UP Farming 14➜15");
        assertNotNull(up);
        assertEquals("FARMING", up.skill());
        assertEquals(15, up.newLevel());
        assertNull(SkillLineParser.parseLevelUp("Farming 14➜15"));
        assertNull(SkillLineParser.parseLevelUp("SKILL LEVEL UP"));
    }

    @Test
    void resentActionBarCountsOnce() {
        final SkillXpTracker tracker = SkillXpTracker.getInstance();
        final var a = SkillLineParser.parseXpGain("+10 TestSkill (10/100)");
        final var b = SkillLineParser.parseXpGain("+10 TestSkill (20/100)");
        assertTrue(tracker.accept(a));
        assertFalse(tracker.accept(a));
        assertTrue(tracker.accept(b));
    }
}
