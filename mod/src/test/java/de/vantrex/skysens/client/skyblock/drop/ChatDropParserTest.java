package de.vantrex.skysens.client.skyblock.drop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lines from the user's own logs (26.1.2 profile, 2026), colour codes stripped as the parser gets them. */
class ChatDropParserTest {

    private static ChatDrop parse(String line) {
        return ChatDropParser.parse(line).orElseThrow(() -> new AssertionError("no drop: " + line));
    }

    @Test
    void plainRareDrop() {
        final ChatDrop drop = parse("RARE DROP! Nether Star");
        assertEquals(DropSignal.RARE_DROP, drop.signal());
        assertEquals(DropTierEnum.RARE, drop.tier());
        assertEquals("NETHER_STAR", drop.id());
        assertEquals(1, drop.amount());
        assertNull(drop.magicFind());
    }

    @Test
    void magicFindWithoutPercent() {
        final ChatDrop drop = parse("RARE DROP! Enchanted String (+188 Magic Find)");
        assertEquals("ENCHANTED_STRING", drop.id());
        assertEquals("Enchanted String", drop.item());
        assertEquals("188", drop.magicFind());
    }

    @Test
    void runeInParenthesesWithStar() {
        final ChatDrop drop = parse("VERY RARE DROP! (◆ Lavatears Rune I) (+323% ✯ Magic Find)");
        assertEquals(DropTierEnum.VERY_RARE, drop.tier());
        assertEquals("LAVATEARS_RUNE;1", drop.id());
        assertEquals("Lavatears Rune I", drop.item());
        assertEquals("323", drop.magicFind());
        assertEquals("(◆ Lavatears Rune I) (+323% ✯ Magic Find)", drop.text());
        assertEquals("(◆ Lavatears Rune I)", ChatDropParser.withoutMagicFind(drop.text()));
    }

    @Test
    void countInsideParentheses() {
        final ChatDrop drop = parse("VERY RARE DROP! (3x Foul Flesh) (+177 Magic Find)");
        assertEquals("FOUL_FLESH", drop.id());
        assertEquals("Foul Flesh", drop.name());
        assertEquals(3, drop.amount());
        assertEquals(64, parse("RARE DROP! (64x Toxic Arrow Poison) (+280% ✯ Magic Find)").amount());
    }

    @Test
    void enchantedBook() {
        final ChatDrop drop = parse("RARE DROP! Enchanted Book (Smoldering I) (+404 ✯ Magic Find)");
        assertEquals("ENCHANTMENT_SMOLDERING_1", drop.id());
        assertEquals(1, drop.amount());
    }

    @Test
    void higherTiers() {
        assertEquals(DropTierEnum.CRAZY_RARE, parse("CRAZY RARE DROP! (Sinful Dice) (+172 Magic Find)").tier());
        assertEquals("SINFUL_DICE", parse("CRAZY RARE DROP! (Sinful Dice) (+172 Magic Find)").id());
        assertEquals(DropTierEnum.INSANE, parse("INSANE DROP! (Warden Heart)").tier());
    }

    @Test
    void youDugOutAndYouDropped() {
        assertEquals("GRIFFIN_FEATHER", parse("RARE DROP! You dug out a Griffin Feather!").id());
        assertEquals("MYTHOS_FRAGMENT", parse("RARE DROP! You dug out a Mythos Fragment!").id());
        final ChatDrop melon = parse("RARE DROP! You dropped 48x Enchanted Melon Slice!");
        assertEquals("ENCHANTED_MELON_SLICE", melon.id());
        assertEquals(48, melon.amount());
    }

    @Test
    void dugOutCoinsAreNotAnItemDrop() {
        assertTrue(ChatDropParser.parse("Wow! You dug out 10,000 coins!").isEmpty());
        assertTrue(ChatDropParser.parse("RARE DROP! You dug out 25,000 coins!").isEmpty());
        assertTrue(ChatDropParser.parse("RARE DROP! You dug out 1.5M Coins!").isEmpty());
        assertEquals("GRIFFIN_FEATHER", parse("RARE DROP! You dug out a Griffin Feather!").id());
    }

    @Test
    void doubleSpaceAfterPrefix() {
        assertEquals("FINE_ONYX_GEMSTONE", parse("RARE DROP!  Fine Onyx Gemstone (+137 Magic Find)").id());
    }

    @Test
    void petDrop() {
        final ChatDrop drop = parse("PET DROP! RARE Scatha");
        assertEquals(DropSignal.PET_DROP, drop.signal());
        assertNull(drop.tier());
        assertEquals("PET DROP!", drop.prefix());
    }

    @Test
    void compactEnchantmentIsADrop() {
        final ChatDrop drop = parse("COMPACT! You found an Enchanted Hard Stone!");
        assertEquals(DropSignal.COMPACT, drop.signal());
        assertEquals("ENCHANTED_HARD_STONE", drop.id());
        assertEquals("Enchanted Hard Stone", drop.name());
        assertEquals(1, drop.amount());
        assertNull(drop.tier());
        assertEquals("ENCHANTED_GLACITE", parse("COMPACT! You found an Enchanted Glacite!").id());
        assertEquals("ENCHANTED_GOLD_INGOT", parse("COMPACT! You found an Enchanted Gold Ingot!").id());
    }

    @Test
    void identicalLinesAreEachADrop() {
        // the raw hook sees every repeat; nothing in the parser merges them
        assertEquals(parse("COMPACT! You found an Enchanted Hard Stone!"), parse("COMPACT! You found an Enchanted Hard Stone!"));
    }

    @Test
    void stackedSuffixIsIgnored() {
        assertEquals("ENCHANTED_HARD_STONE", parse("COMPACT! You found an Enchanted Hard Stone! (2)").id());
        assertEquals("NETHER_STAR", parse("RARE DROP! Nether Star (3)").id());
    }

    @Test
    void playerMessagesAreNotDrops() {
        assertTrue(ChatDropParser.parse("Co-op > [MVP+] Vantrex: RARE DROP! Nether Star").isEmpty());
        assertTrue(ChatDropParser.parse("[525] [MVP+] eveternet: COMPACT! You found an Enchanted Hard Stone!").isEmpty());
        assertTrue(ChatDropParser.parse("[Sacks] +64 items. (Last 5s.)").isEmpty());
    }

    @Test
    void fishingTreasureWithCountAndIcon() {
        final ChatDrop drop = parse(" GOOD CATCH! You caught a Raw Cod x16!");
        assertEquals(DropSignal.TREASURE, drop.signal());
        assertEquals("GOOD CATCH!", drop.prefix());
        assertEquals("RAW_COD", drop.id());
        assertEquals(16, drop.amount());
        assertEquals("Raw Cod", drop.name());
    }

    @Test
    void fishingTreasureArticlesAndRanks() {
        assertEquals("ENCHANTED_GLOWSTONE_DUST", parse(" GOOD CATCH! You caught an Enchanted Glowstone Dust x4!").id());
        assertEquals(100, parse(" GOOD CATCH! You caught Fig Log x100!").amount());
        assertEquals("FLAMES", parse(" GOOD CATCH! You caught a Flames!").id());
        assertEquals("LAVA_SHELL", parse(" GREAT CATCH! You caught a Lava Shell!").id());
        assertEquals("OUTSTANDING CATCH!", parse(" OUTSTANDING CATCH! You caught a Flames x3!").prefix());
        assertEquals("GREAT JUNK CATCH!", parse(" GREAT JUNK CATCH! You caught a Busted Belt Buckle!").prefix());
        assertEquals("RUSTY_COIN", parse(" GOOD JUNK CATCH! You caught a Rusty Coin!").id());
        assertEquals("INFERNO_KOI_SHARD", parse(" GOOD CATCH! You caught an Inferno Koi Shard x2!").id());
        assertEquals(2, parse(" GOOD CATCH! You caught an Inferno Koi Shard x2!").amount());
    }

    @Test
    void fishingTreasurePet() {
        final ChatDrop drop = parse(" GREAT CATCH! You caught a [Lvl 1] COMMON Squid!");
        assertEquals("SQUID;0", drop.id());
        assertEquals(1, drop.amount());
    }

    @Test
    void fishingCoinsAndChatAreNoItemDrops() {
        assertTrue(ChatDropParser.parse(" GOOD CATCH! You caught a 44,757 Coins!").isEmpty());
        assertTrue(ChatDropParser.parse("Party > [MVP++] Vantrex: GOOD CATCH! You caught a Raw Cod x16!").isEmpty());
    }


    /** Garden pest drops (user's logs: 1.21.10 profile April 2026 and 26.1.2 June 2026) carry a farming bonus, not Magic Find. */
    @Test
    void pestDropFarmingBonus() {
        final ChatDrop vinyl = parse("RARE DROP! Slow and Groovy Vinyl (+2,070☘)");
        assertEquals("SLOW_AND_GROOVY_VINYL", vinyl.id());
        assertEquals("Slow and Groovy Vinyl", vinyl.item());
        assertNull(vinyl.magicFind());
        assertTrue(ChatDropParser.hasFarmingBonus(vinyl.text()));
        final ChatDrop blocks = parse("RARE DROP! Enchanted Brown Mushroom Block x3 (+2,070☘)");
        assertEquals("ENCHANTED_BROWN_MUSHROOM_BLOCK", blocks.id());
        assertEquals(3, blocks.amount());
        assertEquals("SLOW_AND_GROOVY_VINYL", parse("RARE DROP! Slow and Groovy Vinyl (+130☀)").id());
        assertEquals("MUTANT_NETHER_WART", parse("RARE DROP! Mutant Nether Wart x9 (+2,455☘)").id());
        assertEquals(9, parse("RARE DROP! Mutant Nether Wart x9 (+2,455☘)").amount());
        assertEquals("EPIC_SLUG", parse("PET DROP! EPIC Slug (+2,458☘)").id());
        // SkyHanni's pest drop regex test (not in the user's logs)
        assertEquals("NOT_JUST_A_PEST_VINYL", parse("RARE DROP! Not Just a Pest Vinyl (Cocoaleech)").id());
    }

    @Test
    void pristineGem() {
        // the log loses the gem glyph and keeps its space
        final ChatDrop drop = parse("PRISTINE! You found  Flawed Peridot Gemstone x21!");
        assertEquals(DropSignal.PRISTINE, drop.signal());
        assertEquals("FLAWED_PERIDOT_GEMSTONE", drop.id());
        assertEquals(21, drop.amount());
        assertEquals("FLAWED_ONYX_GEMSTONE", parse("PRISTINE! You found ☠ Flawed Onyx Gemstone x16!").id());
        assertEquals(16, parse("PRISTINE! You found ☠ Flawed Onyx Gemstone x16!").amount());
    }

    @Test
    void pestLoot() {
        final ChatDrop drop = parse("You received 39x Enchanted Red Mushroom for killing a Slug!");
        assertEquals(DropSignal.PEST, drop.signal());
        assertEquals("ENCHANTED_RED_MUSHROOM", drop.id());
        assertEquals(39, drop.amount());
        assertEquals("Slug", drop.text());
        assertEquals("Earthworm", parse("You received 244x Enchanted Melon Slice for killing an Earthworm!").text());
        assertEquals("Praying Mantis", parse("You received 96x Enchanted Wild Rose for killing a Praying Mantis!").text());
        assertEquals("OVERCLOCKER_3000", parse("You received 1x Overclocker 3000 for killing a Slug!").id());
        // the Golden Goblin's powder is no item drop
        assertTrue(ChatDropParser.parse("You received 750 ᠅ Mithril Powder from killing a Golden Goblin!").isEmpty());
        assertTrue(ChatDropParser.parse("You received rewards for killing a DIAMOND GOBLIN:").isEmpty());
    }

    @Test
    void magicFindIsNoFarmingBonus() {
        final ChatDrop sorrow = parse("RARE DROP! Sorrow (+273  Magic Find)");
        assertEquals("SORROW", sorrow.id());
        assertEquals("273", sorrow.magicFind());
        assertTrue(!ChatDropParser.hasFarmingBonus(sorrow.text()));
        assertEquals("TARANTULA_SILK", parse("RARE DROP! (Tarantula Silk)").id());
    }


    /** Crop Fever bonus crops (user's logs, 26.1.2 profile, 2026-06-28); "RARE CROP!" lines are no fever drops. */
    @Test
    void cropFeverDrops() {
        final ChatDrop uncommon = ChatDropParser.parseCropFever("UNCOMMON DROP! You dropped 24x Enchanted Melon Slice!").orElseThrow();
        assertEquals(DropSignal.CROP_FEVER, uncommon.signal());
        assertEquals("UNCOMMON DROP!", uncommon.prefix());
        assertNull(uncommon.tier());
        assertEquals("ENCHANTED_MELON_SLICE", uncommon.id());
        assertEquals(24, uncommon.amount());
        final ChatDrop rare = ChatDropParser.parseCropFever("RARE DROP! You dropped 48x Enchanted Melon Slice!").orElseThrow();
        assertEquals(DropTierEnum.RARE, rare.tier());
        assertEquals(48, rare.amount());
        final ChatDrop crazy = ChatDropParser.parseCropFever("CRAZY RARE DROP! You dropped 4x Enchanted Melon!").orElseThrow();
        assertEquals(DropTierEnum.CRAZY_RARE, crazy.tier());
        assertEquals("ENCHANTED_MELON", crazy.id());
        assertEquals("ENCHANTED_MELON_SLICE", ChatDropParser.parseCropFever("UNCOMMON DROP! You dropped 24x Enchanted Melon Slice! (2)").orElseThrow().id());
        assertTrue(ChatDropParser.parseCropFever("RARE CROP! Squash (+110☀)").isEmpty());
        assertTrue(ChatDropParser.parseCropFever("RARE DROP! Nether Star").isEmpty());
        assertTrue(ChatDropParser.parseCropFever("Party > X: RARE DROP! You dropped 48x Enchanted Melon Slice!").isEmpty());
        // outside a fever the plain parser sees the RARE ones as ordinary drops and ignores the UNCOMMON one
        assertEquals(DropSignal.RARE_DROP, parse("RARE DROP! You dropped 48x Enchanted Melon Slice!").signal());
        assertTrue(ChatDropParser.parse("UNCOMMON DROP! You dropped 24x Enchanted Melon Slice!").isEmpty());
        assertTrue(ChatDropParser.parse("RARE CROP! Squash (+110☀)").isEmpty());
        assertEquals("Crop Fever", DropService.activityOf(uncommon));
    }

    /** The bonus crops are in the sack summary too: 24 + 48 + 24 from chat, "+665" from the sack (user's 2026-06-28 log). */
    @Test
    void cropFeverDropsUseUpTheirSackEntry() {
        final DropMemory memory = new DropMemory();
        for (final String line : new String[]{"UNCOMMON DROP! You dropped 24x Enchanted Melon Slice!",
                "RARE DROP! You dropped 48x Enchanted Melon Slice!", "UNCOMMON DROP! You dropped 24x Enchanted Melon Slice! (2)"}) {
            final ChatDrop drop = ChatDropParser.parseCropFever(line).orElseThrow();
            memory.remember(drop.id(), drop.amount(), 0);
        }
        // the rest of the summary is farmed crops: Garden, not Crop Fever
        assertEquals(665 - 96, memory.subtract("ENCHANTED_MELON_SLICE", 665, 13_000));
    }

}
