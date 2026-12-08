package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The bank balances of the tab list's Profile widget, e.g. {@code Bank: 1B / 2} (co-op bank / personal bank) or
 * {@code Bank: 5.2M} (a profile without personal banks). The game rounds them ({@code 1B}, {@code 250.5M},
 * {@code 12.3k}), so they are approximate; an exact source (the banker menu) is a TODO. Pure, unit tested.
 */
public final class BankTabLine {

    private static final String AMOUNT = "([\\d,]+(?:\\.\\d+)?[kKmMbB]?)";
    private static final Pattern BANK = Pattern.compile("^Bank: " + AMOUNT + "(?: / " + AMOUNT + ")?$");

    private BankTabLine() {
    }

    /**
     * The balances.
     *
     * @param profile  the profile's (co-op) bank
     * @param personal the personal bank, null if the line shows only one balance
     */
    public record Balances(double profile, @Nullable Double personal) {
    }

    /** The balances from the tab list lines (formatting stripped), null if no line shows them. */
    public static @Nullable Balances parse(@NotNull List<String> tabLines) {
        for (final String raw : tabLines) {
            final Matcher m = BANK.matcher(raw.trim());
            if (!m.matches()) {
                continue;
            }
            final double profile = amount(m.group(1));
            if (Double.isNaN(profile)) {
                return null;
            }
            final double personal = m.group(2) == null ? Double.NaN : amount(m.group(2));
            return new Balances(profile, Double.isNaN(personal) ? null : personal);
        }
        return null;
    }

    /** "1B" -> 1e9, "250.5M" -> 250.5e6, "12,345" -> 12345; NaN if malformed. */
    static double amount(@NotNull String text) {
        final String clean = text.replace(",", "");
        final char last = Character.toLowerCase(clean.charAt(clean.length() - 1));
        final double factor = switch (last) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            default -> 1;
        };
        final String number = factor == 1 ? clean : clean.substring(0, clean.length() - 1);
        try {
            return Double.parseDouble(number.toLowerCase(Locale.ROOT)) * factor;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
