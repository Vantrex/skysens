package de.vantrex.skysens.client.features.coins;

import de.vantrex.skysens.client.features.coins.CoinsAttributor.Change;
import de.vantrex.skysens.client.features.coins.CoinsLineParser.Hint;
import de.vantrex.skysens.client.skyblock.player.PurseParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoinsTest {

    // ---- purse sidebar

    @Test
    void purseLines() {
        assertEquals(OptionalLong.of(4_233_385), PurseParser.parse(List.of("Purse: 4,233,385")));
        assertEquals(OptionalLong.of(423_085_776), PurseParser.parse(List.of("Purse: 423,085,776 (+5)")));
        assertEquals(OptionalLong.of(423_085_776), PurseParser.parse(List.of("Purse: 423,085,776 (-6,666,666)")));
        assertEquals(OptionalLong.of(423_085_766), PurseParser.parse(List.of("Piggy: 423,085,766")));
        // team prefix "Piggy: 301,788" + suffix ",444" joined
        assertEquals(OptionalLong.of(301_788_444), PurseParser.parse(List.of("Piggy: 301,788,444")));
        assertEquals(OptionalLong.of(12), PurseParser.parse(List.of("Date: Late Spring 4th", "Purse: 12", "Bits: 5")));
        assertTrue(PurseParser.parse(List.of("Bits: 5", "Purse of gold")).isEmpty());
    }

    // ---- chat lines

    private static Hint hint(String line) {
        return CoinsLineParser.parse(line).orElseThrow(() -> new AssertionError("no hint: " + line));
    }

    @Test
    void bankLines() {
        Hint deposit = hint("Deposited 3.4M coins! There's now 995.3M coins in the account!");
        assertEquals("BANK", deposit.reason());
        assertEquals(-3_400_000, deposit.coins());
        assertEquals(50_000, deposit.tolerance());
        Hint small = hint("Deposited 384k coins! There's now 1B coins in the account!");
        assertEquals(-384_000, small.coins());
        assertEquals(500, small.tolerance());
        Hint withdraw = hint("Withdrew 3M coins! There's now 996.9M coins left in the account!");
        assertEquals(3_000_000, withdraw.coins());
        assertEquals(500_000, withdraw.tolerance());
        assertEquals(-1_234, hint("Deposited 1,234 coins! There's now 5 coins in the account!").coins());
    }

    @Test
    void noPurseChangeLines() {
        assertTrue(CoinsLineParser.parse("Since you've been away you earned 48,273 coins as interest in your personal bank account!").isEmpty());
        assertTrue(CoinsLineParser.parse("You have just received 0 coins as interest in your personal bank account!").isEmpty());
        assertTrue(CoinsLineParser.parse("Took 96k coins from your bank for auto-slayer...").isEmpty());
        assertTrue(CoinsLineParser.parse("You can only open the personal bank every 1 hour!").isEmpty());
        assertTrue(CoinsLineParser.parse("You bought Extra Farming Fortune!").isEmpty());
        assertTrue(CoinsLineParser.parse("+10 Kill Combo +2 coins per kill").isEmpty());
        assertTrue(CoinsLineParser.parse("You died and your piggy bank cracked!").isEmpty());
    }

    @Test
    void npcDeathAndBoxLines() {
        Hint sold = hint("You sold Tool Exp Capsule x1 for 100,000 Coins!");
        assertEquals("NPC_SELL", sold.reason());
        assertEquals(100_000, sold.coins());
        assertEquals(0, sold.tolerance());
        Hint back = hint("You bought back Pretty Fly Vinyl x1 for 50,000 Coins!");
        assertEquals("NPC_BUY", back.reason());
        assertEquals(-50_000, back.coins());
        Hint death = hint("You died and lost 34,298.4 coins!");
        assertEquals("DEATH", death.reason());
        assertEquals(-34_298.4, death.coins(), 0.0001);
        Hint box = hint(" ☺ You claimed 500,000 coins from the Jerry Box!");
        assertEquals("DROP", box.reason());
        assertEquals(500_000, box.coins());
    }

    // ---- attribution

    @Test
    void firstReadingIsBaseline() {
        CoinsAttributor a = new CoinsAttributor();
        assertTrue(a.onReading(1_000_000, 0).isEmpty());
        assertTrue(a.poll(10_000).isEmpty());
        assertTrue(a.isKnown());
    }

    @Test
    void resetMakesNextReadingABaseline() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000, 0);
        a.reset();
        assertFalse(a.isKnown());
        assertTrue(a.onReading(9_000_000, 1_000).isEmpty());
        assertTrue(a.poll(10_000).isEmpty());
    }

    @Test
    void hintBeforeDiff() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000_000, 0);
        assertTrue(a.addHint("NPC_SELL", 100_000, 0, 1_000).isEmpty());
        assertEquals(List.of(new Change("NPC_SELL", 100_000)), a.onReading(1_100_000, 1_500));
        assertTrue(a.poll(20_000).isEmpty());
    }

    @Test
    void diffBeforeHint() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000_000, 0);
        assertTrue(a.onReading(1_100_000, 1_000).isEmpty());
        assertEquals(List.of(new Change("NPC_SELL", 100_000)), a.addHint("NPC_SELL", 100_000, 0, 1_800));
    }

    @Test
    void abbreviatedBankAmountWithinTolerance() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(10_000_000, 0);
        a.addHint("BANK", -3_400_000, 50_000, 500);
        // the real amount was 3,412,345; the stored change is the real diff
        assertEquals(List.of(new Change("BANK", -3_412_345)), a.onReading(6_587_655, 1_000));
    }

    @Test
    void unexplainedDiffIsOtherAfterTheWait() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000, 0);
        assertTrue(a.onReading(1_300, 1_000).isEmpty());
        assertTrue(a.poll(3_000).isEmpty());
        assertEquals(List.of(new Change("OTHER", 300)), a.poll(4_000));
        assertTrue(a.poll(9_000).isEmpty());
    }

    @Test
    void wrongAmountHintDoesNotExplain() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000_000, 0);
        a.addHint("NPC_SELL", 100_000, 0, 500);
        // purse rose by something else; the sell hint (exact, fits) explains its part, the rest is OTHER
        assertTrue(a.onReading(1_100_250, 1_000).isEmpty());
        assertEquals(List.of(new Change("NPC_SELL", 100_000), new Change("OTHER", 250)), a.poll(4_500));
    }

    @Test
    void hintOfOtherSignIsNotUsed() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000_000, 0);
        a.addHint("NPC_SELL", 100_000, 0, 500);
        a.onReading(900_000, 1_000);
        assertEquals(List.of(new Change("OTHER", -100_000)), a.poll(4_500));
    }

    @Test
    void twoHintsOneDiffAndNoDoubleCount() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(0, 0);
        a.addHint("NPC_SELL", 100, 0, 100);
        a.addHint("NPC_SELL", 200, 0, 200);
        assertEquals(List.of(new Change("NPC_SELL", 100), new Change("NPC_SELL", 200)), a.onReading(300, 1_000));
        // a later identical diff finds no hint left
        a.onReading(600, 1_500);
        assertEquals(List.of(new Change("OTHER", 300)), a.poll(5_000));
    }

    @Test
    void sameAmountHintsExplainOneDiffEach() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(0, 0);
        a.addHint("NPC_SELL", 100, 0, 100);
        assertEquals(List.of(new Change("NPC_SELL", 100)), a.onReading(100, 200));
        assertTrue(a.onReading(200, 300).isEmpty());
        assertEquals(List.of(new Change("OTHER", 100)), a.poll(4_000));
    }

    @Test
    void oldHintExpires() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(0, 0);
        a.addHint("NPC_SELL", 100, 0, 0);
        assertTrue(a.poll(20_000).isEmpty());
        a.onReading(100, 20_100);
        assertEquals(List.of(new Change("OTHER", 100)), a.poll(25_000));
    }

    @Test
    void bazaarEventHintWithTolerance() {
        CoinsAttributor a = new CoinsAttributor();
        a.onReading(5_000_000, 0);
        a.addHint("BAZAAR", -905_657, 1, 1_000);
        assertEquals(List.of(new Change("BAZAAR", -905_657)), a.onReading(4_094_343, 1_200));
    }
}
