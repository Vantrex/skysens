package de.vantrex.skysens.client.notification;

import lombok.Getter;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A second action bar, drawn as its own line right above the vanilla one, so Hypixel's action bar (health, defense,
 * mana) stays visible. Like the vanilla action bar it shows one message at a time; messages sent while another one is
 * shown wait their turn, but not for long (see {@link MessageQueue}). Send through {@link de.vantrex.skysens.client.util.ClientUtil#sendSecondaryActionBar}.
 * Drawn by {@link de.vantrex.skysens.client.features.actionbar.SecondaryActionBarHud}, which can be moved in the HUD
 * editor. Client thread.
 */
public final class SecondaryActionBar {

    @Getter
    private static final SecondaryActionBar instance = new SecondaryActionBar();

    private final MessageQueue<Component> queue = new MessageQueue<>();

    private SecondaryActionBar() {
    }

    /**
     * Shows the message for the given time. Without override it waits while another message is shown, and its time
     * starts once it is shown. With override it replaces the shown message right away.
     */
    public void show(@NotNull Component message, long durationMs, boolean override) {
        this.queue.show(message, durationMs, override, System.currentTimeMillis());
    }

    /**
     * Puts the message in place of the previous one, whether that is shown (its time starts over) or still waiting.
     * Without a previous message it is shown like {@link #show} without override. For messages that update
     * themselves, e.g. a counter.
     */
    public void replace(@Nullable Component previous, @NotNull Component message, long durationMs) {
        this.queue.replace(previous, message, durationMs, System.currentTimeMillis());
    }

    /**
     * Hides the message or drops it from the waiting ones, but only if it is the given one, so a caller doesn't hide
     * someone else's message.
     */
    public void clear(@Nullable Component message) {
        this.queue.clear(message);
    }

    /** The shown message, null if there is none. Moves on to the next waiting message once it expired. */
    public @Nullable Component current() {
        return this.queue.current(System.currentTimeMillis());
    }

}
