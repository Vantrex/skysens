package de.vantrex.skysens.client.features.bi.dashboard;

import java.util.Locale;

/** Number and duration formatting of the dashboard. */
final class Format {

    private Format() {
    }

    /** Compact number: {@code 950}, {@code 12.3k}, {@code 4.21M}, {@code 1.05B}. */
    static String compact(double value) {
        final double abs = Math.abs(value);
        final String sign = value < 0 ? "-" : "";
        if (abs >= 1e9) {
            return sign + trim(abs / 1e9, abs >= 1e11 ? 0 : abs >= 1e10 ? 1 : 2) + "B";
        }
        if (abs >= 1e6) {
            return sign + trim(abs / 1e6, abs >= 1e8 ? 0 : abs >= 1e7 ? 1 : 2) + "M";
        }
        if (abs >= 1e3) {
            return sign + trim(abs / 1e3, abs >= 1e5 ? 0 : 1) + "k";
        }
        return sign + trim(abs, abs >= 100 || abs == Math.rint(abs) ? 0 : 1);
    }

    /** Coins with a sign for non-zero values: {@code +1.2M}, {@code -40k}, {@code 0}. */
    static String signedCoins(double value) {
        return value > 0 ? "+" + compact(value) : compact(value);
    }

    /** {@code 3h 40m}, {@code 12m}, {@code 45s}, {@code 2d 4h}. */
    static String duration(long ms) {
        final long seconds = Math.max(0, ms) / 1000;
        if (seconds < 60) {
            return seconds + "s";
        }
        final long minutes = seconds / 60;
        if (minutes < 10 && seconds % 60 != 0) {
            return minutes + "m " + (seconds % 60) + "s";
        }
        if (minutes < 60) {
            return minutes + "m";
        }
        final long hours = minutes / 60;
        if (hours < 48) {
            return hours + "h " + (minutes % 60) + "m";
        }
        return (hours / 24) + "d " + (hours % 24) + "h";
    }

    /** {@code 62%}. */
    static String percent(double fraction) {
        return Math.round(fraction * 100) + "%";
    }

    /** A count with thousands separators. */
    static String count(long count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    private static String trim(double value, int decimals) {
        String text = String.format(Locale.ROOT, "%." + decimals + "f", value);
        if (text.contains(".")) {
            text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return text;
    }
}
