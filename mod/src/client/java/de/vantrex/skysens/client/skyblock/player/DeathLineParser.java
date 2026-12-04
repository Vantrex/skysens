package de.vantrex.skysens.client.skyblock.player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the player's own death message from a chat line (formatting codes stripped). Pure text, unit tested.
 * <p>
 * <b>Unverified in game.</b> The format is taken from SkyHanni's public {@code PlayerDeathManager}
 * (github.com/SkyHanniStudios/SkyHanni, regex {@code " ☠ (?<name>\w+) (?<reason>.+)"}, with the test lines
 * {@code " ☠ You fell into the void."}, {@code " ☠ You burned to death."}, {@code " ☠ You were killed by Bladesoul."}).
 * It has not been captured in the dev client yet (T018).
 * <ul>
 *   <li>Only lines about <b>You</b> match. Other players' deaths ("ZeroHazel was killed by Ashfang.") are never
 *   parsed, the BI rules forbid tracking other players.</li>
 *   <li>Dungeon deaths end in "and became a ghost" and are left to the dungeon run (its {@code deaths} attribute);
 *   they are not {@code player.death}.</li>
 * </ul>
 * The cause is the killer for "You were killed by X." ({@code X}), otherwise the rest of the sentence without the
 * final period ({@code fell into the void}, {@code burned to death}, {@code died}).
 */
public final class DeathLineParser {

    private static final Pattern OWN_DEATH = Pattern.compile("^\\s*☠ You (.+?)\\.?\\s*$");
    private static final Pattern KILLED_BY = Pattern.compile("^were killed by (.+)$");
    private static final int MAX_CAUSE = 128;

    private DeathLineParser() {
    }

    /** The cause of the player's own death outside a dungeon, or {@code null} if the line is not that. */
    public static @Nullable String parseCause(@NotNull String line) {
        final Matcher matcher = OWN_DEATH.matcher(line);
        if (!matcher.matches()) {
            return null;
        }
        String reason = matcher.group(1);
        if (reason.endsWith("and became a ghost")) {
            return null;
        }
        final Matcher killed = KILLED_BY.matcher(reason);
        if (killed.matches()) {
            reason = killed.group(1);
        }
        return reason.length() > MAX_CAUSE ? reason.substring(0, MAX_CAUSE) : reason;
    }
}
