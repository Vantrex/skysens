package de.vantrex.skysens.client.features.slayer.profit;


import de.vantrex.skysens.client.util.NumberUtil;

import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what a slayer quest cost to start. Pure logic, no game access, unit tested with lines from real logs.
 * <ul>
 *     <li>Auto-slayer takes the coins from the bank and says so right before "SLAYER QUEST STARTED!":
 *     "Took 96k coins from your bank for auto-slayer..." (abbreviated, so only as exact as the line).</li>
 *     <li>A quest started at Maddox is paid from the purse: the first purse decrease of a plausible size within a few
 *     seconds around the start message is the cost (what SkyHanni does too). Coins earned meanwhile only make the
 *     decrease look smaller between two readings, they never hide it completely.</li>
 * </ul>
 * One cost per quest. The bank line wins over a purse decrease. Called on the client thread.
 */
final class QuestCostDetector {

    private static final Pattern BANK_LINE = Pattern.compile("^Took ([\\d,.]+[kKmM]?) coins from your bank for auto-slayer\\.\\.\\.$");

    /** A purse decrease up to this long before the start message may be its cost (the sidebar can be ahead of chat). */
    static final long BEFORE_MS = 3_000;
    /** A purse decrease up to this long after the start message is its cost. */
    static final long AFTER_MS = 8_000;
    /** The bank line comes right before or after the start message. */
    static final long BANK_MS = 10_000;
    /** The cheapest tier I quest costs 2,000 coins, the dearest a few hundred thousand. */
    static final double MIN_COST = 1_000;
    static final double MAX_COST = 2_000_000;

    private long lastPurse = -1;
    private double lastDecrease;
    private long lastDecreaseMs;
    private double pendingBank;
    private long pendingBankMs;
    private long questStartMs;
    private boolean questOpen;

    /** The coins of an auto-slayer bank line, empty for any other line. */
    static OptionalDouble parseBankLine(String line) {
        final Matcher matcher = BANK_LINE.matcher(line.trim());
        if (!matcher.matches()) {
            return OptionalDouble.empty();
        }
        try {
            return OptionalDouble.of(NumberUtil.parseAbbreviated(matcher.group(1)));
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    /** The purse is unknown from now on (island change, sidebar without purse), so the next reading is no change. */
    void resetPurse() {
        this.lastPurse = -1;
        this.lastDecrease = 0;
    }

    /** A new quest started; returns its cost if the bank line or a purse decrease already told it. */
    OptionalDouble onQuestStart(boolean startSeen, long now) {
        this.questOpen = startSeen;
        this.questStartMs = now;
        if (!startSeen) {
            return OptionalDouble.empty();
        }
        if (this.pendingBank > 0 && now - this.pendingBankMs <= BANK_MS) {
            return this.close(this.pendingBank);
        }
        if (this.lastDecrease > 0 && now - this.lastDecreaseMs <= BEFORE_MS) {
            return this.close(this.lastDecrease);
        }
        return OptionalDouble.empty();
    }

    /** The quest ended, a later purse decrease is not its cost. */
    void onQuestEnd() {
        this.questOpen = false;
    }

    /** An auto-slayer bank line; returns the cost if it belongs to the running quest, else keeps it for the next start. */
    OptionalDouble onBank(double coins, long now) {
        if (coins <= 0) {
            return OptionalDouble.empty();
        }
        if (this.questOpen && now - this.questStartMs <= BANK_MS) {
            return this.close(coins);
        }
        this.pendingBank = coins;
        this.pendingBankMs = now;
        return OptionalDouble.empty();
    }

    /** A purse reading of the sidebar; returns the cost if this is the decrease that paid the running quest. */
    OptionalDouble onPurse(long purse, long now) {
        final long before = this.lastPurse;
        this.lastPurse = purse;
        if (before < 0 || purse >= before) {
            return OptionalDouble.empty();
        }
        final double decrease = before - purse;
        if (decrease < MIN_COST || decrease > MAX_COST) {
            return OptionalDouble.empty();
        }
        this.lastDecrease = decrease;
        this.lastDecreaseMs = now;
        if (this.questOpen && now - this.questStartMs <= AFTER_MS) {
            return this.close(decrease);
        }
        return OptionalDouble.empty();
    }

    private OptionalDouble close(double cost) {
        this.questOpen = false;
        this.pendingBank = 0;
        this.lastDecrease = 0;
        return OptionalDouble.of(cost);
    }

    /** For tests: whether a quest is waiting for its cost. */
    boolean isWaiting() {
        return this.questOpen;
    }


}
