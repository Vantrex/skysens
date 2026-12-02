package de.vantrex.skysens.client.features.trading;

import de.vantrex.skysens.client.features.trading.TradeLineParser.Trade;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeLineParserTest {

    private static Trade parse(String line) {
        return TradeLineParser.parse(line, "Vantrex").orElseThrow(() -> new AssertionError("no trade: " + line));
    }

    private static void ignored(String line) {
        final Optional<Trade> trade = TradeLineParser.parse(line, "Vantrex");
        assertTrue(trade.isEmpty(), line + " -> " + trade);
    }

    @Test
    void buyOrderPlaced() {
        final Trade t = parse("[Bazaar] Buy Order Setup! 1x Booster Cookie for 13,718,179 coins.");
        assertEquals("bazaar.order.placed", t.type());
        assertEquals("BOOSTER_COOKIE", t.key());
        assertEquals("Booster Cookie", t.attributes().get("item"));
        assertEquals(1.0, t.amount());
        assertEquals(-13_718_179.0, t.coins());
        assertEquals("BUY", t.attributes().get("side"));
        assertEquals("13718179", t.attributes().get("pricePerUnit"));
    }

    @Test
    void sellOfferPlacedCostsNothing() {
        final Trade t = parse("[Bazaar] Sell Offer Setup! 6x Turbo-Melon I for 550,372 coins.");
        assertEquals(0.0, t.coins());
        assertEquals(6.0, t.amount());
        assertEquals("SELL", t.attributes().get("side"));
    }

    @Test
    void filled() {
        final Trade t = parse("[Bazaar] Your Sell Offer for 4x Turbo-Melon I was filled!");
        assertEquals("bazaar.order.filled", t.type());
        assertTrue(t.mark());
        assertEquals("SELL", t.attributes().get("side"));
        assertEquals("BUY", parse("[Bazaar] Your Buy Order for 1x Booster Cookie was filled!").attributes().get("side"));
    }

    @Test
    void buyClaimMovesNoCoins() {
        final Trade t = parse("[Bazaar] Claimed 128x Potato worth 76.8 coins bought for 0.6 each!");
        assertEquals("bazaar.order.claimed", t.type());
        assertEquals(0.0, t.coins());
        assertEquals(128.0, t.amount());
        assertEquals("0.6", t.attributes().get("pricePerUnit"));
    }

    @Test
    void sellClaimHasCoinsAndTax() {
        final Trade t = parse("[Bazaar] Claimed 774,855 coins from selling 2x Feast Flask at 391,836 each!");
        assertEquals(774_855.0, t.coins());
        assertEquals("FEAST_FLASK", t.key());
        assertEquals("391836", t.attributes().get("pricePerUnit"));
        assertEquals("8817", t.attributes().get("tax"));
    }

    @Test
    void cancelled() {
        final Trade buy = parse("[Bazaar] Cancelled! Refunded 1,720,294 coins from cancelling Buy Order!");
        assertEquals(1_720_294.0, buy.coins());
        assertNull(buy.key());
        final Trade sell = parse("[Bazaar] Cancelled! Refunded 2x Turbo-Warts I from cancelling Sell Offer!");
        assertEquals("ENCHANTMENT_TURBO_WARTS_1", sell.key());
        assertEquals("Turbo-Warts I", sell.attributes().get("item"));
        assertEquals(2.0, sell.amount());
        assertEquals(0.0, sell.coins());
    }

    @Test
    void instant() {
        final Trade bought = parse("[Bazaar] Bought 3x Heavy Pearl for 905,657 coins!");
        assertEquals("bazaar.instant", bought.type());
        assertEquals(-905_657.0, bought.coins());
        final Trade sold = parse("[Bazaar] Sold 10x Spectre Dust for 255.0 coins!");
        assertEquals(255.0, sold.coins());
        assertEquals("SELL", sold.attributes().get("side"));
    }

    @Test
    void symbolsInItemNames() {
        final Trade t = parse("[Bazaar] Bought 1x ❁ Flawless Jasper Gemstone for 1,000 coins!");
        assertEquals("FLAWLESS_JASPER_GEMSTONE", t.key());
        assertEquals("❁ Flawless Jasper Gemstone", t.attributes().get("item"));
        assertEquals("ESSENCE_WITHER", parse("[Bazaar] Bought 5x Wither Essence for 100 coins!").key());
    }

    @Test
    void bazaarNoiseAndFailuresAreIgnored() {
        for (String line : new String[]{
                "[Bazaar] Putting goods in escrow...", "[Bazaar] Submitting buy order...", "[Bazaar] Submitting sell offer...",
                "[Bazaar] Claiming order...", "[Bazaar] Executing instant buy...", "[Bazaar] Executing instant sell...",
                "[Bazaar] Cancelling order...", "[Bazaar] Couldn't find any buyers for Dirt!", "[Bazaar] You cannot afford this!",
                "[Bazaar] Placing orders is on cooldown for up to 1 minute!", "[Bazaar] You reached your maximum of 21 Bazaar orders!",
                "[Bazaar] The Buy Orders for this item changed too much!", "[Bazaar] Seems like a volatile market!",
                "[Bazaar] You have goods to claim on this order!",
                "[Bazaar] Order Flipped! 40x Mana Disintegrator for 177,154 coins of total expected profit.",
                "[Coflnet]: Your buy-order for 1x Dirt has been outbid"}) {
            ignored(line);
        }
    }

    @Test
    void stackedDuplicateIsIgnored() {
        ignored("[Bazaar] Bought 3x Heavy Pearl for 905,657 coins! (2)");
    }

    @Test
    void auctionListedOnlyForOwnName() {
        final Trade t = parse("[MVP++] Vantrex created a BIN auction for Travel Scroll to Howling Cave at 69,000 coins!");
        assertEquals("ah.listed", t.type());
        assertEquals("Travel Scroll to Howling Cave", t.key());
        assertEquals("69000", t.attributes().get("price"));
        assertEquals("true", t.attributes().get("bin"));
        assertTrue(TradeLineParser.parse("[MVP+] Other created a BIN auction for Dirt at 5 coins!", "Vantrex").isEmpty());
        assertTrue(TradeLineParser.parse("[MVP++] Vantrex created a BIN auction for Dirt at 5 coins!", null).isEmpty());
        ignored("BIN Auction started for Travel Scroll to Howling Cave!");
    }

    @Test
    void auctionSold() {
        final Trade t = parse("You collected 69,000 coins from selling Travel Scroll to Howling Cave to [MVP+] SomeBuyer in an auction!");
        assertEquals("ah.sold", t.type());
        assertEquals("Travel Scroll to Howling Cave", t.key());
        assertEquals(69_000.0, t.coins());
        assertEquals("Dirt", parse("You collected 5 coins from selling Dirt to Buyer in an auction!").key());
        ignored("[AUCTION] Buyer bought Travel Scroll to Howling Cave for 69,000 coins CLICK");
        ignored("[MVP++] Vantrex collected an auction for 69,000 coins!");
    }

    @Test
    void auctionBought() {
        final Trade t = parse("You purchased Crimson Helmet ✪✪✪✪✪ for 240,000 coins!");
        assertEquals("ah.bought", t.type());
        assertEquals(-240_000.0, t.coins());
        assertEquals("Crimson Helmet", t.key());
        assertEquals("Crimson Helmet ✪✪✪✪✪", t.attributes().get("item"));
        ignored("You purchased Mining Frenzy I!");
        ignored("You purchased Remote Perk Shop!");
        ignored("Visit the Auction House to collect your item!");
    }

    @Test
    void auctionClaimedCancelledExpired() {
        assertEquals("ah.claimed", parse("You claimed Crimson Helmet from [MVP] Seller's auction!").type());
        final Trade cancelled = parse("You canceled your auction for Red Tulip Dye!");
        assertEquals("ah.cancelled", cancelled.type());
        assertEquals("Red Tulip Dye", cancelled.key());
        final Trade expired = parse("You claimed Open Shop back from your expired auction!");
        assertEquals("ah.cancelled", expired.type());
        assertEquals("true", expired.attributes().get("expired"));
        ignored("[MVP++] Vantrex cancelled an auction for Red Tulip Dye!");
        ignored("[MVP++] Vantrex collected an expired auction!");
        ignored("You cannot bid on your own auctions!");
        ignored("Escrow refunded 10x Bone!");
        ignored("Putting item in escrow...");
        assertFalse(TradeLineParser.parse("hello", "Vantrex").isPresent());
    }
}
