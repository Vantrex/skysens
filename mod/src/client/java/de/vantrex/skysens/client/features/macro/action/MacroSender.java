package de.vantrex.skysens.client.features.macro.action;

import de.vantrex.skysens.client.features.macro.MacroConstants;
import de.vantrex.skysens.client.skyblock.server.TransferCooldownTracker;
import de.vantrex.skysens.client.util.ChatLimits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Sends commands and chat for macros, with sanitising, a length cap and two limits:
 * <ul>
 *     <li>a gap of {@link MacroConstants#GLOBAL_RATE_LIMIT_MS} after every send (also sends from the transfer queue);</li>
 *     <li>a sliding window of {@link MacroConstants#PRESS_WINDOW_MAX} server-bound presses per
 *     {@link MacroConstants#PRESS_WINDOW_MS}, counted when the press is accepted ({@link #admit}), whether the command
 *     goes out now or waits in {@link TransferWaitQueue}. Spamming a key therefore cannot fill the queue.</li>
 * </ul>
 * Client thread only.
 */
public final class MacroSender {

    /** Hypixel's chat length limit. Longer text is refused, never truncated. */
    public static final int MAX_LENGTH = ChatLimits.MAX_CHAT_LENGTH;
    /** The same limit for a command, which counts its "/" (see {@link ChatLimits}). */
    public static final int MAX_COMMAND_LENGTH = ChatLimits.MAX_COMMAND_LENGTH;

    private static long lastSentAt;
    /** Accept times of recent server-bound presses, oldest first. */
    private static final Deque<Long> ADMITTED = new ArrayDeque<>();

    private MacroSender() {
    }

    /** Strips colour codes, newlines and characters Hypixel rejects, and collapses whitespace. */
    public static String sanitize(String text) {
        return ChatLimits.replaceIllegalCharacters(text.replaceAll("§.?", "")).replaceAll("\\s+", " ").trim();
    }

    /** Milliseconds until the next server-bound press is accepted, 0 when allowed now. */
    public static long rateLimitRemaining() {
        final long now = System.currentTimeMillis();
        long remaining = sendGapRemaining(now);
        pruneWindow(now);
        if (ADMITTED.size() >= MacroConstants.PRESS_WINDOW_MAX) {
            remaining = Math.max(remaining, ADMITTED.peekFirst() + MacroConstants.PRESS_WINDOW_MS - now);
        }
        return Math.max(0, remaining);
    }

    /** Counts an accepted server-bound press (sent now or queued) against the press window. */
    public static void admit() {
        ADMITTED.addLast(System.currentTimeMillis());
    }

    /** Milliseconds since the last macro send. */
    static long sinceLastSend() {
        return System.currentTimeMillis() - lastSentAt;
    }

    static long sendGapRemaining(long now) {
        return Math.max(0, lastSentAt + MacroConstants.GLOBAL_RATE_LIMIT_MS - now);
    }

    private static void pruneWindow(long now) {
        while (!ADMITTED.isEmpty() && now - ADMITTED.peekFirst() >= MacroConstants.PRESS_WINDOW_MS) {
            ADMITTED.pollFirst();
        }
    }

    public static ActionOutcome sendCommand(String raw) {
        String command = sanitize(raw);
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        if (command.isBlank()) {
            return ActionOutcome.failed("empty command");
        }
        if (command.length() <= MAX_COMMAND_LENGTH && TransferWaitQueue.shouldWait(command)) {
            if (!TransferWaitQueue.enqueue(command)) {
                return ActionOutcome.failed("too many commands waiting for the transfer cooldown");
            }
            return ActionOutcome.waiting(TransferCooldownTracker.getInstance().remainingMs());
        }
        return send(command, true);
    }

    /** Sends a command that was held by {@link TransferWaitQueue}. The caller checked the gaps. */
    static boolean sendNow(String command) {
        return send(command, true).isRan();
    }

    public static ActionOutcome sendChat(String raw) {
        final String message = sanitize(raw);
        if (message.isEmpty()) {
            return ActionOutcome.failed("empty message");
        }
        if (message.startsWith("/")) {
            return ActionOutcome.failed("chat messages must not start with /");
        }
        return send(message, false);
    }

    private static ActionOutcome send(String text, boolean command) {
        final int maxLength = command ? MAX_COMMAND_LENGTH : MAX_LENGTH;
        if (text.length() > maxLength) {
            return ActionOutcome.failed("too long (" + text.length() + " > " + maxLength + ")");
        }
        final ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return ActionOutcome.failed("not connected");
        }
        if (command) {
            connection.sendCommand(text);
        } else {
            connection.sendChat(text);
        }
        lastSentAt = System.currentTimeMillis();
        if (command) {
            TransferWaitQueue.noteSent(text);
        }
        return ActionOutcome.ran();
    }

}
