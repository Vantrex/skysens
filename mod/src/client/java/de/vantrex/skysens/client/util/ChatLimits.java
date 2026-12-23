package de.vantrex.skysens.client.util;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * What Hypixel accepts from the client in chat, and helpers to make text fit it.
 * <p>
 * Vanilla's chat box takes 256 characters <em>including</em> the leading "/" of a command, and that is the limit
 * Hypixel enforces. The client sends commands without the slash ({@code connection.sendCommand("pc ...")}) and the
 * packet itself has no length check, so a 256-character command goes out fine but is 257 characters on the server
 * side, and the sender gets disconnected. Commands are therefore capped at {@link #MAX_COMMAND_LENGTH} (255).
 */
@UtilityClass
public class ChatLimits {

    /** The longest chat message (not a command) Hypixel accepts. */
    public static final int MAX_CHAT_LENGTH = 256;
    /** The longest command, without its leading "/", that stays within {@link #MAX_CHAT_LENGTH} with the slash. */
    public static final int MAX_COMMAND_LENGTH = MAX_CHAT_LENGTH - 1;

    private static final String ELLIPSIS = "...";

    /**
     * Replaces characters a 1.8 server rejects as "Illegal characters in chat" (control characters below 32 and
     * DEL) and the non-breaking spaces some number formats emit with a plain space.
     */
    public @NotNull String replaceIllegalCharacters(@NotNull String text) {
        final StringBuilder clean = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            clean.append(c < ' ' || c == 127 || c == '\u00A0' || c == '\u202F' || c == '\u2007' ? ' ' : c);
        }
        return clean.toString();
    }

    /**
     * Joins as many leading parts as fit into {@code maxLength}; the rest is dropped whole, so put the most important
     * parts first. If not even the first part fits, it is shortened with {@link #truncate(String, int)}.
     */
    public @NotNull String joinFitting(@NotNull List<String> parts, @NotNull String separator, int maxLength) {
        final StringBuilder joined = new StringBuilder();
        for (final String part : parts) {
            final int needed = joined.length() + (joined.isEmpty() ? 0 : separator.length()) + part.length();
            if (needed > maxLength) {
                break;
            }
            if (!joined.isEmpty()) {
                joined.append(separator);
            }
            joined.append(part);
        }
        if (joined.isEmpty() && !parts.isEmpty()) {
            return truncate(parts.getFirst(), maxLength);
        }
        return joined.toString();
    }

    /**
     * The text cut to at most {@code maxLength} characters at the last " | " or space, with "..." appended, so no
     * word is cut in half. Text that fits is returned unchanged.
     */
    public @NotNull String truncate(@NotNull String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        if (maxLength <= ELLIPSIS.length()) {
            return text.substring(0, Math.max(0, maxLength));
        }
        final int limit = maxLength - ELLIPSIS.length();
        int cut = text.lastIndexOf(" | ", limit);
        if (cut <= 0) {
            cut = text.lastIndexOf(' ', limit);
        }
        if (cut <= 0) {
            cut = limit;
        }
        return text.substring(0, cut).stripTrailing() + ELLIPSIS;
    }

}
