package de.vantrex.skysens.client.features.macro.action;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.config.categories.general.TransferCooldownQueueMode;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.features.macro.MacroConstants;
import de.vantrex.skysens.client.features.macro.engine.MacroGate;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.event.TransferCooldownDeniedEvent;
import de.vantrex.skysens.client.skyblock.event.TransferCooldownEndEvent;
import de.vantrex.skysens.client.skyblock.event.TransferCooldownStartEvent;
import de.vantrex.skysens.client.skyblock.server.TransferCooldownTracker;
import de.vantrex.skysens.client.util.ClientUtil;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * Holds macro commands that Hypixel would refuse right after a server switch, and sends them when the transfer
 * cooldown is over. Only used when the "Wait for transfer cooldown" option is on. Client thread only.
 * <p>
 * The queue never bursts:
 * <ul>
 *     <li>at most {@link MacroConstants#MAX_HELD} commands wait (presses are also limited by
 *     {@link MacroSender#rateLimitRemaining()});</li>
 *     <li>one at a time: after a transfer-limited command is sent it is <i>in flight</i>, and the next one waits until
 *     a transfer cooldown starts (the command moved the player, or Hypixel refused it), or
 *     {@link MacroConstants#TRANSFER_IN_FLIGHT_TIMEOUT_MS} passes without either (e.g. {@code /bz});</li>
 *     <li>held commands go out at least {@link MacroConstants#QUEUE_SEND_GAP_MS} after the previous macro send;</li>
 *     <li>a command is dropped (with a hint) when the queue made no progress for {@link MacroConstants#HELD_MAX_AGE_MS}:
 *     its age counts from when it was queued or from the last command the queue sent, whichever is later, so the
 *     third of three queued transfers is not dropped just for waiting behind the other two.</li>
 * </ul>
 * One press sends at most one command: a command Hypixel refused is not sent again (only a hint is shown).
 */
public final class TransferWaitQueue {

    /** A held command; {@code cooldownKey} (nullable) is the action node cooldown to start once it is really sent. */
    private record Held(String command, long queuedAtMs, @Nullable String cooldownKey, long cooldownMs) {
    }

    private record Sent(String command, long atMs) {
    }

    private static final Deque<Held> QUEUE = new ArrayDeque<>();
    /** The last command a macro sent, to tell the player when Hypixel refused it. */
    private static @Nullable Sent lastSent;
    /** The last transfer-limited command sent whose result (transfer or refusal) is not known yet. */
    private static @Nullable Sent inFlight;
    /** When the queue last sent a held command. */
    private static long lastProgressMs;

    private TransferWaitQueue() {
    }

    public static void init() {
        EventListenerRegistry.REGISTRY.registerListener(event -> pump(), TransferCooldownEndEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> inFlight = null, TransferCooldownStartEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(TransferWaitQueue::onDenied, TransferCooldownDeniedEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> clear(), SkyblockQuitEvent.class);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
    }

    /**
     * Whether this command has to wait instead of being sent now: it is transfer-limited and a cooldown runs, another
     * transfer-limited command is still in flight, or commands are already waiting (so it cannot overtake them).
     */
    static boolean shouldWait(String command) {
        if (!SkysensConfig.getInstance().generalCategory.waitForTransferCooldown) {
            return false;
        }
        final TransferCooldownTracker tracker = TransferCooldownTracker.getInstance();
        if (!tracker.isTransferLimited(command)) {
            return false;
        }
        return tracker.isCooldownActive() || isInFlight(System.currentTimeMillis()) || !QUEUE.isEmpty();
    }

    /**
     * Holds a command until it may be sent, as the queue mode says. Returns false when the queue is full and the
     * command was not held.
     */
    static boolean enqueue(String command) {
        final Held held = new Held(command, System.currentTimeMillis(), null, 0);
        if (SkysensConfig.getInstance().generalCategory.transferCooldownQueueMode == TransferCooldownQueueMode.KEEP_NEWEST) {
            QUEUE.clear();
            QUEUE.addLast(held);
            return true;
        }
        if (QUEUE.size() >= MacroConstants.MAX_HELD) {
            return false;
        }
        QUEUE.addLast(held);
        return true;
    }

    /**
     * Ties the node cooldown to the command that was just enqueued: it starts when the command is actually sent, and
     * never if the command is dropped. Also counts the press in the press-rate window at that point.
     */
    public static void attachCooldown(String cooldownKey, long cooldownMs) {
        final Held last = QUEUE.pollLast();
        if (last != null) {
            QUEUE.addLast(new Held(last.command(), last.queuedAtMs(), cooldownKey, cooldownMs));
        }
    }

    /** Called by {@link MacroSender} for every command a macro sent. */
    static void noteSent(String command) {
        final Sent sent = new Sent(command, System.currentTimeMillis());
        lastSent = sent;
        if (TransferCooldownTracker.getInstance().isTransferLimited(command)) {
            inFlight = sent;
        }
    }

    public static int size() {
        return QUEUE.size();
    }

    public static void clear() {
        QUEUE.clear();
        lastSent = null;
        inFlight = null;
    }

    /** Called every client tick and when the cooldown ends. Sends at most one held command. */
    public static void pump() {
        if (QUEUE.isEmpty()) {
            return;
        }
        if (!SkysensConfig.getInstance().macroCategory.enabled
                || !SkysensConfig.getInstance().generalCategory.waitForTransferCooldown) {
            QUEUE.clear(); // macros or the option were switched off: nothing may be sent later
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return; // between worlds: hold, the next tick in a world decides
        }
        final long now = System.currentTimeMillis();
        QUEUE.removeIf(held -> {
            final boolean stale = now - Math.max(held.queuedAtMs(), lastProgressMs) > MacroConstants.HELD_MAX_AGE_MS;
            if (stale) {
                ClientUtil.sendDebug("Macro command /" + held.command() + " dropped: waited too long");
                MacroHints.show("/" + held.command() + " not sent: waited too long");
            }
            return stale;
        });
        if (QUEUE.isEmpty()
                || TransferCooldownTracker.getInstance().isCooldownActive()
                || isInFlight(now)
                || MacroSender.sendGapRemaining(now) > 0
                || MacroSender.sinceLastSend() < MacroConstants.QUEUE_SEND_GAP_MS) {
            return;
        }
        if (MacroGate.check() != MacroGate.State.WORLD) {
            return; // a screen is open (or not in the world): hold, no macro acts while a menu is open
        }
        final Held held = QUEUE.pollFirst();
        if (held == null || !MacroSender.sendNow(held.command())) {
            return;
        }
        lastProgressMs = now;
        MacroSender.admit();
        if (held.cooldownKey() != null) {
            CooldownTracker.getInstance().start(held.cooldownKey(), held.cooldownMs());
        }
    }

    private static boolean isInFlight(long now) {
        final Sent sent = inFlight;
        if (sent == null) {
            return false;
        }
        if (now - sent.atMs() >= MacroConstants.TRANSFER_IN_FLIGHT_TIMEOUT_MS) {
            inFlight = null;
            return false;
        }
        return true;
    }

    /** The command a macro sent was refused anyway: never resend it (one press, one command), just say so. */
    private static void onDenied(TransferCooldownDeniedEvent event) {
        inFlight = null;
        final Sent sent = lastSent;
        if (sent == null || event.getCommand() == null || !sameCommand(event.getCommand(), sent.command())
                || System.currentTimeMillis() - sent.atMs() > TransferCooldownTracker.RECENT_SEND_MS) {
            return; // not a macro's command
        }
        lastSent = null;
        MacroHints.show("/" + sent.command() + " was refused (transfer cooldown), press again");
    }

    /** Whether the refused command is the one the macro sent (Hypixel refused the last command, not necessarily ours). */
    private static boolean sameCommand(String refused, String sent) {
        return normalize(refused).equals(normalize(sent));
    }

    private static String normalize(String command) {
        final String trimmed = command.trim();
        return (trimmed.startsWith("/") ? trimmed.substring(1) : trimmed).trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

}
