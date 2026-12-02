package de.vantrex.skysens.client.skyblock.player;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the purse from the sidebar lines (formatting codes already stripped, team prefix and suffix already joined,
 * as {@code ScoreboardUtil.getSidebarLines()} returns them). Pure text, unit tested.
 * <p>
 * The line is {@code Purse: 423,085,776}, or {@code Piggy: ...} while a piggy bank is in use, with an optional
 * short-lived change marker such as {@code (+5)} that is ignored (the diff is computed from the values).
 */
public final class PurseParser {

    private static final Pattern PURSE = Pattern.compile("^(?:Purse|Piggy): ([\\d,]+)(?:\\.\\d+)?(?:\\s*\\([+-][\\d,.]+\\)?)?\\s*$");

    private PurseParser() {
    }

    /** The purse, empty if no line shows it. */
    public static @NotNull OptionalLong parse(@NotNull List<String> lines) {
        for (final String line : lines) {
            final Matcher matcher = PURSE.matcher(line.trim());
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
