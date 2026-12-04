package de.vantrex.skysens.client.skyblock.player;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Bits and Motes balances from the sidebar lines (formatting codes stripped, team prefix and suffix joined,
 * as {@code ScoreboardUtil.getSidebarLines()} returns them). Pure text, unit tested.
 * <p>
 * <b>Unverified in game.</b> Formats from SkyHanni's public repo (github.com/SkyHanniStudios/SkyHanni):
 * {@code BitsApi.bitsScoreboardPattern} {@code "^Bits: §b(?<amount>[\d,.]+).*$"} (test line {@code Bits: §b140,965}) and
 * {@code ScoreboardPattern.motesPattern} {@code "(?:§.)*Motes: (?:§.)*(?<motes>[\d,]+).*"} (test line
 * {@code Motes: §5137,242}). Bits are shown in the normal sidebar, Motes only in the Rift. Not captured in the dev
 * client yet (T018). Anything after the number (a change marker, a decimal part) is ignored.
 */
public final class BitsMotesParser {

    private static final Pattern BITS = Pattern.compile("^Bits: ([\\d,]+)(?:\\.\\d+)?.*$");
    private static final Pattern MOTES = Pattern.compile("^Motes: ([\\d,]+).*$");

    private BitsMotesParser() {
    }

    public static @NotNull OptionalLong parseBits(@NotNull List<String> lines) {
        return find(BITS, lines);
    }

    public static @NotNull OptionalLong parseMotes(@NotNull List<String> lines) {
        return find(MOTES, lines);
    }

    private static OptionalLong find(Pattern pattern, List<String> lines) {
        for (final String line : lines) {
            final Matcher matcher = pattern.matcher(line.trim());
            if (matcher.matches()) {
                try {
                    return OptionalLong.of(Long.parseLong(matcher.group(1).replace(",", "")));
                } catch (NumberFormatException e) {
                    return OptionalLong.empty();
                }
            }
        }
        return OptionalLong.empty();
    }
}
