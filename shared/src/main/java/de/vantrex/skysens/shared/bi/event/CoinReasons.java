package de.vantrex.skysens.shared.bi.event;

/**
 * Values of {@code key} on {@code coins.change}: why the purse changed. Persisted names, never rename one.
 * See {@code docs/architecture/bi.md#coins-and-activity-t009}.
 */
public final class CoinReasons {

    /** Coins from selling to an NPC shop. */
    public static final String NPC_SELL = "NPC_SELL";
    /** Coins spent at an NPC shop (the buy-back line). */
    public static final String NPC_BUY = "NPC_BUY";
    /** Coins moved to or from the bank. Not a gain or loss in net worth. */
    public static final String BANK = "BANK";
    /** Player to player trade. Reserved: no trade line has been captured yet, so nothing records it. */
    public static final String TRADE = "TRADE";
    /** Bazaar coins, from the {@code bazaar.*} events. */
    public static final String BAZAAR = "BAZAAR";
    /** Auction House coins, from the {@code ah.*} events. */
    public static final String AH = "AH";
    /** Coins that dropped or were given as a reward (Jerry Box). */
    public static final String DROP = "DROP";
    /** Coins lost by dying. */
    public static final String DEATH = "DEATH";
    /** A purse change no known line or event explains. */
    public static final String OTHER = "OTHER";

    private CoinReasons() {
    }
}
