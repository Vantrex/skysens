package de.vantrex.skysens.client.chatcommand;

import de.vantrex.skysens.client.util.Brand;
import de.vantrex.skysens.client.util.ChatUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The last chat messages the player sent (typed by the player or sent by the mod), to tell whether the next message
 * would be blocked by Hypixel as a repeat ("You cannot say the same message twice!"). Only then
 * {@link ChatUtil#withAntiSpam(String)} is needed.
 * <p>
 * Messages are compared normalised (see {@link #normalize(String)}) and fuzzy, see {@link #SIMILARITY_THRESHOLD}.
 * Thread safe.
 */
public final class RecentMessages {

    /** How many of the last sent messages a new message is compared with. */
    public static final int HISTORY_SIZE = 4;
    /** Normalised messages at least this similar (0 to 1, from the edit distance) count as a repeat. */
    public static final double SIMILARITY_THRESHOLD = 0.8;

    /** Chat commands whose argument is the message, optionally after a player name for private messages. */
    private static final Pattern CHAT_COMMAND = Pattern.compile(
            "^(?:(?:pc|pchat|party chat|cc|cchat|coopchat|gc|gchat|guild chat|ac|achat|all chat|r|reply)"
                    + "|(?:msg|w|tell|whisper|m|t) \\w{1,16})\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORMATTING_CODE = Pattern.compile("[§&][0-9a-fk-or]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUFFIX = Pattern.compile(ChatUtil.ANTI_SPAM_SUFFIX_REGEX + "$");
    private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}]+");

    private final ArrayDeque<String> history = new ArrayDeque<>(HISTORY_SIZE + 1);

    /** A chat message the player typed or the mod sent (no command). */
    public void recordChat(@NotNull String message) {
        this.record(message);
    }

    /** A command (without the leading slash). Only commands that send a chat message are recorded. */
    public void recordCommand(@NotNull String command) {
        final String body = messageOf(command);
        if (body != null) {
            this.record(body);
        }
    }

    /** Whether the message, or the message of this chat command, repeats one of the last {@value #HISTORY_SIZE}. */
    public boolean isRepeat(@NotNull String chatCommand) {
        final String body = messageOf(chatCommand);
        final String normalized = normalize(body != null ? body : chatCommand);
        synchronized (this.history) {
            for (final String previous : this.history) {
                if (similarity(previous, normalized) >= SIMILARITY_THRESHOLD) {
                    return true;
                }
            }
        }
        return false;
    }

    private void record(String message) {
        final String normalized = normalize(message);
        synchronized (this.history) {
            this.history.addLast(normalized);
            while (this.history.size() > HISTORY_SIZE) {
                this.history.removeFirst();
            }
        }
    }

    /** The message part of a chat command like "pc hello", or null if the command doesn't send a chat message. */
    static String messageOf(String command) {
        final Matcher matcher = CHAT_COMMAND.matcher(command.trim());
        return matcher.matches() ? matcher.group(1) : null;
    }

    /**
     * The message without our anti spam suffix and brand prefix, formatting codes, numbers and punctuation,
     * lower case and with single spaces. Falls back to the lower case text if nothing is left (e.g. only numbers).
     */
    static String normalize(String message) {
        String text = SUFFIX.matcher(message.trim()).replaceFirst("");
        final String brand = Brand.uncoloredPrefix().trim();
        if (text.startsWith(brand)) {
            text = text.substring(brand.length());
        }
        text = FORMATTING_CODE.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
        final String letters = NOT_LETTERS.matcher(text).replaceAll(" ").trim();
        return letters.isEmpty() ? text.trim().replaceAll("\\s+", " ") : letters;
    }

    /** 1 for equal strings, 0 for nothing in common: one minus the edit distance relative to the longer string. */
    static double similarity(String a, String b) {
        final int longest = Math.max(a.length(), b.length());
        if (longest == 0) {
            return 1;
        }
        return 1.0 - (double) editDistance(a, b) / longest;
    }

    private static int editDistance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                final int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            final int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

}
