package de.vantrex.skysens.shared.bi.event;

import java.util.Optional;

/**
 * How the backend aggregates an event (see {@code docs/architecture/bi.md#event-kinds}). The constant names are
 * persisted names: never rename one. {@link de.vantrex.skysens.shared.bi.api.EventDto#kind()} carries the name as a
 * string, so an unknown kind rejects one event instead of failing the whole batch.
 */
public enum EventKind {

    /** A change (drop, coins in/out, XP gained): {@code SUM(amount)}, {@code SUM(coins)}, {@code COUNT(*)}. */
    DELTA,
    /** An absolute reading (purse, collection count): latest value per {@code (type, key)}. */
    SNAPSHOT,
    /** Time spent, ending at {@code occurredAt}: {@code SUM(durationMs)}, {@code COUNT(*)}. Needs {@code durationMs}. */
    SPAN,
    /** Something happened, no measure: {@code COUNT(*)}. */
    MARK;

    /** The kind with exactly this name, or empty for {@code null} and unknown names. */
    public static Optional<EventKind> parse(String name) {
        if (name == null) {
            return Optional.empty();
        }
        for (EventKind kind : values()) {
            if (kind.name().equals(name)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
