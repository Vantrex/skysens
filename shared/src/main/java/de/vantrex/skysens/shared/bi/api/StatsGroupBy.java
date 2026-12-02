package de.vantrex.skysens.shared.bi.api;

/** Grouping of {@code GET /stats/breakdown} ({@link QueryParams#GROUP_BY}, case-insensitive). Persisted names. */
public enum StatsGroupBy {
    /** The event's {@code key} (item id, activity, ...). */
    KEY,
    ISLAND,
    SOURCE,
    /** The UUID of the player who recorded the event. */
    MEMBER,
    /** The {@code sessionId}. */
    SESSION
}
