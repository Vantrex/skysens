package de.vantrex.skysens.client.skyblock.player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads skill XP gains from the action bar and skill level-ups from chat (formatting codes stripped). Pure text,
 * unit tested.
 * <p>
 * <b>Unverified in game.</b> Both formats are taken from SkyHanni's public {@code SkillApi}
 * (github.com/SkyHanniStudios/SkyHanni), written from its patterns and not copied verbatim, and have not been captured
 * in the dev client yet (T014):
 * <ul>
 *   <li>Action bar, one segment among others: {@code +10.5 Farming (1,234.5/5,000)} (progress to the next level), or
 *   {@code +10.5 Farming (12.34%)} (percent form).</li>
 *   <li>Chat: {@code SKILL LEVEL UP Farming 14➜15} (a longer box with rewards follows, not parsed).</li>
 * </ul>
 */
public final class SkillLineParser {

    private static final Pattern XP_GAIN = Pattern.compile(
            "\\+([\\d,]+(?:\\.\\d+)?) ([A-Za-z]+(?: [A-Za-z]+)?) \\(([\\d,.]+(?:/[\\d,.]+|%))\\)");
    private static final Pattern LEVEL_UP = Pattern.compile(
            "SKILL LEVEL UP ([A-Za-z]+(?: [A-Za-z]+)?) (\\d+)\\s*(?:➜|->|→|➔)\\s*(\\d+)");

    private SkillLineParser() {
    }

    /** One XP gain. {@code progress} is the text in the parentheses, used to tell a repeated action bar from a new gain. */
    public record XpGain(@NotNull String skill, double amount, @NotNull String progress) {
    }

    /** One level-up. */
    public record LevelUp(@NotNull String skill, int newLevel) {
    }

    public static @Nullable XpGain parseXpGain(@NotNull String actionBar) {
        final Matcher matcher = XP_GAIN.matcher(actionBar);
        if (!matcher.find()) {
            return null;
        }
        final double amount;
        try {
            amount = Double.parseDouble(matcher.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        if (amount <= 0) {
            return null;
        }
        return new XpGain(toId(matcher.group(2)), amount, matcher.group(3));
    }

    public static @Nullable LevelUp parseLevelUp(@NotNull String line) {
        final Matcher matcher = LEVEL_UP.matcher(line);
        if (!matcher.find()) {
            return null;
        }
        return new LevelUp(toId(matcher.group(1)), Integer.parseInt(matcher.group(3)));
    }

    private static String toId(String name) {
        return name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }
}
