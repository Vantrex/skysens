package de.vantrex.skysens.client.features.trading;

import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one Bazaar or Auction House chat line (colour codes already stripped) into the BI trade it describes.
 * Pure text in, value out: no Minecraft classes, so it is unit tested with the real Hypixel lines.
 * <p>
 * The formats come from real chat logs (ticket T008). Everything else returns empty on purpose: progress lines
 * ("Submitting buy order..."), failures, other mods' lines, broadcasts about other players' auctions, and the
 * broadcast of the player's own collect/cancel (the "You ..." line is the one that counts, so nothing counts twice).
 * Coins are signed from the player's view. No other player's name is ever kept.
 * <p>
 * Non-BIN auction (bid) lines are placeholders in {@link AuctionBidLines}, disabled until real lines are captured.
 */
public final class TradeLineParser {

    /** Bazaar sell offer totals in chat are after the 1.125% tax; used to estimate the unit price of a new offer. */
    private static final double SELL_TAX = 0.01125;

    private static final String RANK = "(?:\\[[^\\]]+\\] )?";
    private static final String NUM = "([\\d,]+(?:\\.\\d+)?)";
    private static final String INT = "([\\d,]+)";

    // "[Bazaar] Buy Order Setup! 1x Booster Cookie for 13,718,179 coins."
    private static final Pattern SETUP = Pattern.compile("^\\[Bazaar] (Buy Order|Sell Offer) Setup! " + INT + "x (.+) for " + NUM + " coins\\.$");
    // "[Bazaar] Your Buy Order for 1x Booster Cookie was filled!"
    private static final Pattern FILLED = Pattern.compile("^\\[Bazaar] Your (Buy Order|Sell Offer) for " + INT + "x (.+) was filled!$");
    // "[Bazaar] Claimed 1x Booster Cookie worth 13,718,179 coins bought for 13,718,179 each!"
    private static final Pattern CLAIM_BUY = Pattern.compile("^\\[Bazaar] Claimed " + INT + "x (.+) worth " + NUM + " coins bought for " + NUM + " each!$");
    // "[Bazaar] Claimed 774,855 coins from selling 2x Feast Flask at 391,836 each!"
    private static final Pattern CLAIM_SELL = Pattern.compile("^\\[Bazaar] Claimed " + NUM + " coins from selling " + INT + "x (.+) at " + NUM + " each!$");
    // "[Bazaar] Cancelled! Refunded 1,720,294 coins from cancelling Buy Order!"
    private static final Pattern CANCEL_BUY = Pattern.compile("^\\[Bazaar] Cancelled! Refunded " + NUM + " coins from cancelling Buy Order!$");
    // "[Bazaar] Cancelled! Refunded 2x Turbo-Warts I from cancelling Sell Offer!"
    private static final Pattern CANCEL_SELL = Pattern.compile("^\\[Bazaar] Cancelled! Refunded " + INT + "x (.+) from cancelling Sell Offer!$");
    // "[Bazaar] Bought 3x Heavy Pearl for 905,657 coins!" / "[Bazaar] Sold 10x Spectre Dust for 255.0 coins!"
    private static final Pattern INSTANT = Pattern.compile("^\\[Bazaar] (Bought|Sold) " + INT + "x (.+) for " + NUM + " coins!$");

    // "[MVP++] Vantrex created a BIN auction for Travel Scroll to Howling Cave at 69,000 coins!" (own name only).
    // The non-BIN wording ("created an auction") is not captured yet; the optional BIN is a best guess.
    private static final Pattern AH_CREATED = Pattern.compile("^" + RANK + "(\\S+) created an? (BIN )?auction for (.+) at " + INT + " coins!$");
    // "You collected 69,000 coins from selling Travel Scroll to Howling Cave to [MVP+] <player> in an auction!"
    private static final Pattern AH_COLLECTED = Pattern.compile("^You collected " + INT + " coins from selling (.+) to " + RANK + "\\S+ in an auction!$");
    // "You purchased Crimson Helmet 5 stars for 240,000 coins!" (only the price form; "You purchased Mining Frenzy I!" is not AH)
    private static final Pattern AH_PURCHASED = Pattern.compile("^You purchased (.+) for " + INT + " coins!$");
    // "You claimed Crimson Helmet from [MVP] <player>'s auction!"
    private static final Pattern AH_CLAIMED = Pattern.compile("^You claimed (.+) from " + RANK + "\\S+'s auction!$");
    // "You claimed Open Shop back from your expired auction!"
    private static final Pattern AH_EXPIRED = Pattern.compile("^You claimed (.+) back from your expired auction!$");
    // "You canceled your auction for Red Tulip Dye!"
    private static final Pattern AH_CANCELLED = Pattern.compile("^You canceled your auction for (.+)!$");
    /** A chat-stacking mod's repeat counter ("... (2)"): the same line again, not a second event. */
    private static final Pattern STACKED = Pattern.compile(" \\(\\d+\\)$");

    private TradeLineParser() {
    }

    /**
     * One trade as BI records it.
     *
     * @param type       an {@link EventTypes} constant
     * @param mark       true for a MARK event, false for a DELTA
     * @param key        the item, as the chat names it (null when the line doesn't name one)
     * @param amount     units or count, null if unknown
     * @param coins      signed coins from the player's view, null for a MARK
     * @param attributes display attributes ({@link AttributeKeys})
     */
    public record Trade(@NotNull String type, boolean mark, @Nullable String key, @Nullable Double amount,
                        @Nullable Double coins, @NotNull Map<String, String> attributes) {
    }

    /**
     * @param line       one chat line without colour codes
     * @param playerName the player's own name; AH listing broadcasts count only for it. Null skips those.
     */
    public static Optional<Trade> parse(@NotNull String line, @Nullable String playerName) {
        final String text = line.trim();
        if (STACKED.matcher(text).find()) {
            return Optional.empty();
        }
        if (text.startsWith("[Bazaar] ")) {
            return parseBazaar(text);
        }
        return parseAuction(text, playerName);
    }

    private static Optional<Trade> parseBazaar(String text) {
        Matcher m = SETUP.matcher(text);
        if (m.matches()) {
            final boolean buy = isBuy(m.group(1));
            final long units = units(m.group(2));
            final double total = number(m.group(4));
            if (units <= 0) {
                return Optional.empty();
            }
            final double unit = buy ? total / units : Math.round(total / units / (1 - SELL_TAX) * 10) / 10.0;
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_PLACED, false, m.group(3), units, buy ? -total : 0.0)
                    .with(AttributeKeys.SIDE, side(buy)).with(AttributeKeys.PRICE_PER_UNIT, plain(unit)).build());
        }
        m = FILLED.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_FILLED, true, m.group(3), units(m.group(2)), null)
                    .with(AttributeKeys.SIDE, side(isBuy(m.group(1)))).build());
        }
        m = CLAIM_BUY.matcher(text);
        if (m.matches()) {
            // paid when the order was placed, nothing moves now
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_CLAIMED, false, m.group(2), units(m.group(1)), 0.0)
                    .with(AttributeKeys.SIDE, "BUY").with(AttributeKeys.PRICE_PER_UNIT, plain(number(m.group(4)))).build());
        }
        m = CLAIM_SELL.matcher(text);
        if (m.matches()) {
            final double coins = number(m.group(1));
            final long units = units(m.group(2));
            final double each = number(m.group(4));
            final double tax = Math.max(0, units * each - coins);
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_CLAIMED, false, m.group(3), units, coins)
                    .with(AttributeKeys.SIDE, "SELL").with(AttributeKeys.PRICE_PER_UNIT, plain(each))
                    .with(AttributeKeys.TAX, plain(tax)).build());
        }
        m = CANCEL_BUY.matcher(text);
        if (m.matches()) {
            // the message names no item, only the refund
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_CANCELLED, false, null, null, number(m.group(1)))
                    .with(AttributeKeys.SIDE, "BUY").build());
        }
        m = CANCEL_SELL.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.BAZAAR_ORDER_CANCELLED, false, m.group(2), units(m.group(1)), 0.0)
                    .with(AttributeKeys.SIDE, "SELL").build());
        }
        m = INSTANT.matcher(text);
        if (m.matches()) {
            final boolean buy = m.group(1).equals("Bought");
            final double coins = number(m.group(4));
            return Optional.of(trade(EventTypes.BAZAAR_INSTANT, false, m.group(3), units(m.group(2)), buy ? -coins : coins)
                    .with(AttributeKeys.SIDE, side(buy)).build());
        }
        // "Order Flipped!" is ignored: the flipped sell offer isn't priced in the line, only its expected profit
        return Optional.empty();
    }

    private static Optional<Trade> parseAuction(String text, @Nullable String playerName) {
        Matcher m = AH_COLLECTED.matcher(text);
        if (m.matches()) {
            // the buyer is another player: not kept
            return Optional.of(trade(EventTypes.AH_SOLD, false, m.group(2), 1.0, number(m.group(1))).build());
        }
        m = AH_EXPIRED.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.AH_CANCELLED, true, m.group(1), 1.0, null)
                    .with(AttributeKeys.EXPIRED, "true").build());
        }
        m = AH_CLAIMED.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.AH_CLAIMED, true, m.group(1), 1.0, null).build());
        }
        m = AH_CANCELLED.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.AH_CANCELLED, true, m.group(1), 1.0, null).build());
        }
        m = AH_PURCHASED.matcher(text);
        if (m.matches()) {
            return Optional.of(trade(EventTypes.AH_BOUGHT, false, m.group(1), 1.0, -number(m.group(2)))
                    .with(AttributeKeys.BIN, "true").with(AttributeKeys.PRICE, plain(number(m.group(2)))).build());
        }
        m = AH_CREATED.matcher(text);
        if (m.matches() && playerName != null && m.group(1).equalsIgnoreCase(playerName)) {
            return Optional.of(trade(EventTypes.AH_LISTED, true, m.group(3), 1.0, null)
                    .with(AttributeKeys.BIN, String.valueOf(m.group(2) != null))
                    .with(AttributeKeys.PRICE, plain(number(m.group(4)))).build());
        }
        return AuctionBidLines.parse(text);
    }

    /** Bazaar keys are guessed item ids, AH keys the cleaned display name; the chat's name is always the {@code item} attribute. */
    private static Builder trade(String type, boolean mark, @Nullable String name, @Nullable Number amount, @Nullable Double coins) {
        final String shown = name == null ? null : name.trim();
        final String key = shown == null ? null
                : type.startsWith("bazaar.") ? TradeItemIds.guessId(shown) : TradeItemIds.cleanName(shown);
        final Builder builder = new Builder(type, mark, key, amount == null ? null : amount.doubleValue(), coins);
        return shown == null ? builder : builder.with(AttributeKeys.ITEM, shown);
    }

    private static final class Builder {
        private final String type;
        private final boolean mark;
        private final String key;
        private final Double amount;
        private final Double coins;
        private final Map<String, String> attributes = new LinkedHashMap<>();

        private Builder(String type, boolean mark, String key, Double amount, Double coins) {
            this.type = type;
            this.mark = mark;
            this.key = key;
            this.amount = amount;
            this.coins = coins;
        }

        Builder with(String name, String value) {
            attributes.put(name, value);
            return this;
        }

        Trade build() {
            return new Trade(type, mark, key, amount, coins, attributes);
        }
    }

    private static boolean isBuy(String type) {
        return type.startsWith("Buy");
    }

    private static String side(boolean buy) {
        return buy ? "BUY" : "SELL";
    }

    private static long units(String text) {
        return Long.parseLong(text.replace(",", ""));
    }

    private static double number(String text) {
        return Double.parseDouble(text.replace(",", ""));
    }

    /** No exponent, no trailing zeros ("0.6", "391836"). */
    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
