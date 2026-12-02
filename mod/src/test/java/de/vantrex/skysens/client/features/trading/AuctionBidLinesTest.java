package de.vantrex.skysens.client.features.trading;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** One stub per placeholder in {@link AuctionBidLines}. Enable each with the real captured line. */
class AuctionBidLinesTest {

    @Test
    void placeholdersAreDisabledAndMatchNothing() {
        assertTrue(AuctionBidLines.BID_PLACED == null && AuctionBidLines.BID_RAISED == null
                && AuctionBidLines.OUTBID_NOTICE == null && AuctionBidLines.BID_REFUND_COLLECTED == null
                && AuctionBidLines.AUCTION_WON == null && AuctionBidLines.WON_ITEM_CLAIMED == null
                && AuctionBidLines.SELLER_BID_RECEIVED == null && AuctionBidLines.SELLER_AUCTION_ENDED == null
                && AuctionBidLines.SELLER_COLLECTED == null && AuctionBidLines.ENDED_NO_BIDS == null);
        assertTrue(AuctionBidLines.parse("anything").isEmpty());
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.bid, coins -bid, price = bid")
    void bidPlaced() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.bid, coins -extra, price = new total bid")
    void bidRaised() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect no event")
    void outbidNotice() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.bid.refunded, coins +refund")
    void bidRefundCollected() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.bought, bin=false, coins 0, price = final bid")
    void auctionWon() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.claimed, coins 0 (maybe covered by the existing claim line)")
    void wonItemClaimed() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect no event")
    void sellerBidReceived() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect no event")
    void sellerAuctionEnded() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.sold, coins +N")
    void sellerCollected() {
    }

    @Test
    @Disabled("TODO(bid-lines): needs the real line. Expect ah.cancelled expired=true, or nothing")
    void endedNoBids() {
    }
}
