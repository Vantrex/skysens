package de.vantrex.skysens.client.notification;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedList;
import java.util.ListIterator;

/**
 * One message shown at a time, the others waiting their turn. A message that has waited longer than
 * {@link #MAX_WAIT_MS} is thrown away instead of being shown late. Messages are told apart by identity. Times are passed
 * in, no Minecraft types; used by {@link SecondaryActionBar}.
 */
final class MessageQueue<M> {

    static final long MAX_WAIT_MS = 5_000;

    private record Pending<M>(M message, long durationMs, long queuedMs) {
    }

    private final LinkedList<Pending<M>> waiting = new LinkedList<>();
    private @Nullable M message;
    private long untilMs;

    void show(@NotNull M message, long durationMs, boolean override, long now) {
        if (!override && this.current(now) != null) {
            this.waiting.add(new Pending<>(message, durationMs, now));
            return;
        }
        this.display(message, durationMs, now);
    }

    void replace(@Nullable M previous, @NotNull M message, long durationMs, long now) {
        if (previous != null && this.current(now) == previous) {
            this.display(message, durationMs, now);
            return;
        }
        if (previous != null) {
            for (final ListIterator<Pending<M>> it = this.waiting.listIterator(); it.hasNext(); ) {
                if (it.next().message() == previous) {
                    // new content, so its wait starts over
                    it.set(new Pending<>(message, durationMs, now));
                    return;
                }
            }
        }
        this.show(message, durationMs, false, now);
    }

    void clear(@Nullable M message) {
        if (message == null) {
            return;
        }
        this.waiting.removeIf(pending -> pending.message() == message);
        if (this.message == message) {
            this.message = null;
        }
    }

    @Nullable M current(long now) {
        if (this.message != null && now >= this.untilMs) {
            this.message = null;
        }
        while (this.message == null && !this.waiting.isEmpty()) {
            final Pending<M> next = this.waiting.poll();
            if (now - next.queuedMs() <= MAX_WAIT_MS) {
                this.display(next.message(), next.durationMs(), now);
            }
        }
        return this.message;
    }

    private void display(M message, long durationMs, long now) {
        this.message = message;
        this.untilMs = now + durationMs;
    }

}
