package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventSources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a feature records: type, kind and the measures. {@link BiRecorder#record(BiEvent)} adds the envelope (id, time,
 * session, profile, island, zone). Use the constants in {@code EventTypes} / {@code AttributeKeys}, never inline
 * strings. See {@code docs/architecture/bi.md#event-model}.
 *
 * <pre>{@code
 * BiRecorder.getInstance().record(BiEvent.delta(EventTypes.DROP_ITEM).key("ENCHANTED_DIAMOND").amount(1).coins(170_000));
 * }</pre>
 */
public final class BiEvent {

    final String type;
    final EventKind kind;
    @Nullable Long durationMs;
    @Nullable String key;
    @Nullable Double amount;
    @Nullable Double coins;
    String source = EventSources.SKYSENS;
    @Nullable Long occurredAt;
    @Nullable Map<String, String> attributes;
    /** Envelope overrides for events that describe a moment the live state no longer shows. Package only. */
    @Nullable String profileId;
    boolean islandSet;
    @Nullable String island;

    private BiEvent(@NotNull String type, @NotNull EventKind kind) {
        this.type = type;
        this.kind = kind;
    }

    /** A change: a drop, coins in or out, XP gained. */
    public static BiEvent delta(@NotNull String type) {
        return new BiEvent(type, EventKind.DELTA);
    }

    /** An absolute reading: purse, collection count. */
    public static BiEvent snapshot(@NotNull String type) {
        return new BiEvent(type, EventKind.SNAPSHOT);
    }

    /** Time spent, ending now (or at {@link #occurredAt(long)}). */
    public static BiEvent span(@NotNull String type, long durationMs) {
        final BiEvent event = new BiEvent(type, EventKind.SPAN);
        event.durationMs = durationMs;
        return event;
    }

    /** Something happened, no measure. */
    public static BiEvent mark(@NotNull String type) {
        return new BiEvent(type, EventKind.MARK);
    }

    public BiEvent key(@Nullable String key) {
        this.key = key;
        return this;
    }

    public BiEvent amount(double amount) {
        this.amount = amount;
        return this;
    }

    public BiEvent coins(double coins) {
        this.coins = coins;
        return this;
    }

    /** One of {@code EventSources}: {@code skysens} (default), {@code skyhanni} or {@code import}. */
    public BiEvent source(@NotNull String source) {
        this.source = source;
        return this;
    }

    /** Client time it happened (or the span ended), epoch millis. Default: when it is recorded. */
    public BiEvent occurredAt(long epochMillis) {
        this.occurredAt = epochMillis;
        return this;
    }

    /**
     * The profile the event belongs to, when it is no longer the current one (a session that is just ending).
     * Null: the current profile.
     */
    BiEvent profileId(@Nullable String profileId) {
        this.profileId = profileId;
        return this;
    }

    /** The island the event belongs to (null = unknown), instead of the one the player is on when it is recorded. */
    BiEvent island(@Nullable String island) {
        this.islandSet = true;
        this.island = island;
        return this;
    }

    /** Display-only detail. Null values are left out. */
    public BiEvent attribute(@NotNull String key, @Nullable String value) {
        if (value != null) {
            if (attributes == null) {
                attributes = new LinkedHashMap<>();
            }
            attributes.put(key, value);
        }
        return this;
    }
}
