package de.vantrex.skysens.client.skyblock.player;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T018. The lines are taken from SkyHanni's public test lines (PlayerDeathManager, BitsApi, ScoreboardPattern), NOT
 * captured in game: unverified in game.
 */
class BiDeathBitsMotesTest {

    @Test
    void ownDeaths() {
        assertEquals("Bladesoul", DeathLineParser.parseCause(" ☠ You were killed by Bladesoul."));
        assertEquals("fell into the void", DeathLineParser.parseCause(" ☠ You fell into the void."));
        assertEquals("burned to death", DeathLineParser.parseCause(" ☠ You burned to death."));
        assertEquals("died", DeathLineParser.parseCause("☠ You died."));
    }

    @Test
    void otherPlayersAndDungeonDeathsAreIgnored() {
        assertNull(DeathLineParser.parseCause(" ☠ ZeroHazel was killed by Ashfang."));
        assertNull(DeathLineParser.parseCause(" ☠ Someone fell into the void."));
        assertNull(DeathLineParser.parseCause(" ☠ You were killed by Storm and became a ghost."));
        assertNull(DeathLineParser.parseCause(" ☠ You died and became a ghost."));
        assertNull(DeathLineParser.parseCause("You died and lost 34,298.4 coins!"));
        assertNull(DeathLineParser.parseCause("You were killed by a bug."));
    }

    @Test
    void bitsAndMotes() {
        assertEquals(OptionalLong.of(140_965), BitsMotesParser.parseBits(List.of("Purse: 5", "Bits: 140,965")));
        assertEquals(OptionalLong.of(140_965), BitsMotesParser.parseBits(List.of("Bits: 140,965 (+4)")));
        assertEquals(OptionalLong.of(7), BitsMotesParser.parseBits(List.of("Bits: 7.5")));
        assertTrue(BitsMotesParser.parseBits(List.of("Purse: 5", "Bits Available: 12")).isEmpty());
        assertEquals(OptionalLong.of(137_242), BitsMotesParser.parseMotes(List.of("Motes: 137,242")));
        assertTrue(BitsMotesParser.parseMotes(List.of("Bits: 5")).isEmpty());
    }

    @Test
    void gaugeThrottlesChanges() {
        final BitsMotesTracker.Gauge gauge = new BitsMotesTracker.Gauge();
        assertTrue(gauge.accept(10, 0));
        assertFalse(gauge.accept(10, 120_000));
        assertFalse(gauge.accept(11, 30_000));
        assertTrue(gauge.accept(11, 61_000));
        gauge.reset();
        assertTrue(gauge.accept(11, 62_000));
    }
}
