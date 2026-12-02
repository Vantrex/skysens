package de.vantrex.skysens.client.features.fishing.tracker;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lines from the user's own logs (26.1.2 and the other profiles, 2026), colour codes stripped as the parser gets them. */
class FishingLineParserTest {

    private static FishingLine parse(String line) {
        return FishingLineParser.parse(line).orElseThrow(() -> new AssertionError("no fishing line: " + line));
    }

    private static void assertNone(String line) {
        final Optional<FishingLine> parsed = FishingLineParser.parse(line);
        assertTrue(parsed.isEmpty(), "unexpected " + parsed);
    }

    @Test
    void doubleHookCreature() {
        assertEquals(new FishingLine.SeaCreature("Magma Slug", true),
                parse("DOUBLE HOOK! From beneath the lava appears a Magma Slug."));
        assertEquals(new FishingLine.SeaCreature("Stridersurfer", true), parse("DOUBLE HOOK! You caught a Stridersurfer."));
    }

    @Test
    void plainCreature() {
        assertEquals(new FishingLine.SeaCreature("Stridersurfer", false), parse("You caught a Stridersurfer."));
        assertEquals(new FishingLine.SeaCreature("Squid", false), parse("A Squid appeared."));
        assertEquals(new FishingLine.SeaCreature("Lord Jawbus", false),
                parse("You have angered a legendary creature... Lord Jawbus has arrived."));
    }

    @Test
    void doubleHookAnnouncementIsNotACatch() {
        assertNone("It's a Double Hook!");
        assertNone("It's a Double Hook! Woot woot!");
    }

    @Test
    void unknownDoubleHookCreature() {
        assertEquals(new FishingLine.UnknownDoubleHook("A Brand New Beast rises."),
                parse("DOUBLE HOOK! A Brand New Beast rises."));
    }

    @Test
    void trophyFishWithIcon() {
        assertEquals(new FishingLine.TrophyFish("Blobfish", "SILVER"), parse(" TROPHY FISH! You caught Blobfish SILVER!"));
        assertEquals(new FishingLine.TrophyFish("Golden Fish", "BRONZE"), parse(" TROPHY FISH! You caught a Golden Fish BRONZE!"));
        assertEquals(new FishingLine.TrophyFish("Obfuscated-1", "SILVER"), parse(" TROPHY FISH! You caught an Obfuscated-1 SILVER!"));
        assertEquals(new FishingLine.TrophyFish("Steaming-Hot Flounder", "DIAMOND"),
                parse(" TROPHY FISH! You caught Steaming-Hot Flounder DIAMOND!"));
    }

    @Test
    void stackedCounterIsIgnoredButEachLineIsACatch() {
        assertEquals(new FishingLine.TrophyFish("Blobfish", "SILVER"), parse("TROPHY FISH! You caught Blobfish SILVER! (3)"));
    }

    @Test
    void trophyFrogIsNotATrophyFish() {
        assertNone(" TROPHY FROG! You caught Common Frog SILVER!");
    }

    @Test
    void coinTreasure() {
        assertEquals(new FishingLine.CoinsTreasure("GOOD", 44_757), parse(" GOOD CATCH! You caught a 44,757 Coins!"));
        assertEquals(new FishingLine.CoinsTreasure("OUTSTANDING", 1_000), parse("OUTSTANDING CATCH! You caught 1,000 Coins!"));
    }

    @Test
    void treasureItemsAreTheDropPipelines() {
        assertNone(" GOOD CATCH! You caught a Raw Cod x16!");
        assertNone(" GOOD JUNK CATCH! You caught a Rusty Coin!");
    }

    @Test
    void fillet() {
        assertEquals(new FishingLine.Fillet(1, List.of(new FishingLine.Yield("Magmafish", 32))),
                parse("You filleted 1 Trophy Fish and received Magmafish x32!"));
        assertEquals(new FishingLine.Fillet(3, List.of(new FishingLine.Yield("Silver Magmafish", 5), new FishingLine.Yield("Magmafish", 316))),
                parse("You filleted 3 Trophy Fish and received Silver Magmafish x5 and Magmafish x316!"));
    }

    @Test
    void otherPlayersAndChatNeverMatch() {
        assertNone("[502] ☠ [MVP+] DanPlus2: You filleted 2,809 Trophy Fish and received Silver Magmafish x506 and Magmafish x272!");
        assertNone("Party > [MVP++] Vantrex: DOUBLE HOOK: I caught a Magma Pillar!");
        assertNone("Party > [MVP++] Vantrex: I caught a Lord Jawbus!");
        assertNone("You don't have any Trophy Fish in your inventory!");
        assertNone("You caught x3 Honeybuzz Shards!");
        assertNone("CAPTURE! You caught a Tepid and gained a Tepid Shard!");
        assertNone("You sold Hilt of Revelations x1 for 150,000 Coins!");
    }

}
