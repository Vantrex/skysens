package de.vantrex.skysens.client.features.coins;

import de.vantrex.skysens.shared.bi.event.CoinReasons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a chat line (formatting codes stripped) that explains a purse change into a {@link Hint}: the reason and the
 * signed coins the purse should change by. Pure text, unit tested with lines from real game logs (ticket T009).
 * <p>
 * Bank lines state abbreviated amounts ({@code 3.4M}, {@code 384k}), so a hint carries a tolerance: the purse diff
 * only has to be within it. Interest, bank cooldown lines and the auto-slayer bank withdrawal don't change the purse
 * and give no hint. Bazaar and Auction House coins are not parsed here: they come from the {@code bazaar.*} and
 * {@code ah.*} BI events.
 */
public final class CoinsLineParser {

    /** What a chat line says about the purse. {@code coins} is signed from the player's view. */
    public record Hint(@NotNull String reason, double coins, double tolerance) {
    }

    private static final String ABBREVIATED = "([\\d,]+(?:\\.\\d+)?)([kKmMbB]?)";
    private static final Pattern DEPOSIT = Pattern.compile("^Deposited " + ABBREVIATED + " coins! There's now .* coins in the account!$");
    private static final Pattern WITHDRAW = Pattern.compile("^Withdrew " + ABBREVIATED + " coins! There's now .* coins left in the account!$");
    private static final Pattern NPC_SOLD = Pattern.compile("^You sold .+ x\\d+ for ([\\d,]+) Coins!$");
    private static final Pattern NPC_BOUGHT_BACK = Pattern.compile("^You bought back .+ x\\d+ for ([\\d,]+) Coins!$");
    private static final Pattern DEATH = Pattern.compile("^You died and lost ([\\d,]+(?:\\.\\d+)?) coins!$");
    private static final Pattern JERRY_BOX = Pattern.compile("^\\S* ?You claimed ([\\d,]+) coins from the Jerry Box!$");

    private CoinsLineParser() {
    }

    public static @NotNull Optional<Hint> parse(@NotNull String rawLine) {
        final String line = rawLine.trim();
        Matcher m = DEPOSIT.matcher(line);
        if (m.matches()) {
            return abbreviated(CoinReasons.BANK, -1, m);
        }
        m = WITHDRAW.matcher(line);
        if (m.matches()) {
            return abbreviated(CoinReasons.BANK, 1, m);
        }
        m = NPC_SOLD.matcher(line);
        if (m.matches()) {
            return exact(CoinReasons.NPC_SELL, 1, m.group(1));
        }
        m = NPC_BOUGHT_BACK.matcher(line);
        if (m.matches()) {
            return exact(CoinReasons.NPC_BUY, -1, m.group(1));
        }
        m = DEATH.matcher(line);
        if (m.matches()) {
            // the line shows a decimal ("34,298.4"), the sidebar an integer
            final Double value = number(m.group(1));
            return value == null ? Optional.empty() : Optional.of(new Hint(CoinReasons.DEATH, -value, 1));
        }
        m = JERRY_BOX.matcher(line);
        if (m.matches()) {
            return exact(CoinReasons.DROP, 1, m.group(1));
        }
        return Optional.empty();
    }

    private static Optional<Hint> exact(String reason, int sign, String digits) {
        final Double value = number(digits);
        return value == null ? Optional.empty() : Optional.of(new Hint(reason, sign * value, 0));
    }

    private static Optional<Hint> abbreviated(String reason, int sign, Matcher m) {
        final Double value = number(m.group(1));
        if (value == null) {
            return Optional.empty();
        }
        final String suffix = m.group(2).toLowerCase(Locale.ROOT);
        final double multiplier = switch (suffix) {
            case "k" -> 1_000d;
            case "m" -> 1_000_000d;
            case "b" -> 1_000_000_000d;
            default -> 1d;
        };
        final String text = m.group(1);
        final int dot = text.indexOf('.');
        final int decimals = dot < 0 ? 0 : text.length() - dot - 1;
        // half a unit of the last shown digit; a plain number with decimals is within 1 coin
        final double tolerance = suffix.isEmpty() ? (dot < 0 ? 0 : 1) : 0.5 * multiplier / Math.pow(10, decimals);
        return Optional.of(new Hint(reason, sign * value * multiplier, tolerance));
    }

    private static @Nullable Double number(String text) {
        try {
            return Double.parseDouble(text.replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
