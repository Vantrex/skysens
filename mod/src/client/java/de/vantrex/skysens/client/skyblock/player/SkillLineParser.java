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
 * <b>Unverified in game.</b> The formats are taken from SkyHanni's public source
 * (github.com/SkyHanniStudios/SkyHanni, branch beta), not captured in the dev client yet (T014):
 * <ul>
 *   <li>Action bar: {@code SkillApi.kt}, patterns {@code skillPercentPattern}
 *   ({@code "\+(?<gained>[\d.,]+) (?<skillName>.+) \((?<progress>[\d.,]+)%\)"}, test line
 *   {@code +1.1 Mining (48.39%)}) and {@code skillMultiplierPattern}
 *   ({@code "...\((?<current>[\d.,]+)\/(?<needed>[\d,.]+[kmb]?)\)"}, test lines
 *   {@code +6.3 Foraging (24/750)}, {@code +207.2 Hunting (5,183,244/0)}). SkyHanni splits the bar on two spaces
 *   and matches each segment; this parser searches the whole text for the same shape.</li>
 *   <li>Chat: {@code SkillProgress.kt} builds the line it imitates for overflow levels:
 *   {@code "  SKILL LEVEL UP <skill> <old>➜<new>"} (the real Hypixel line is followed by a reward list, not parsed).
 *   SkyHanni has no regex for it, this one is written from that line.</li>
 * </ul>
 */
public final class SkillLineParser {

    private static final Pattern XP_GAIN = Pattern.compile(
            "\\+([\\d,]+(?:\\.\\d+)?) ([A-Za-z]+(?: [A-Za-z]+)?) \\(([\\d,.]+(?:/[\\d,.]+[kmbKMB]?|%))\\)");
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
