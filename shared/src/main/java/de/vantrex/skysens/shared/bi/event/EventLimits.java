package de.vantrex.skysens.shared.bi.event;

/**
 * Validation limits of the BI API. String lengths match the backend's column widths, and
 * {@link EventValidator} also rejects NUL characters (not storable in PostgreSQL text), so an event that passes it
 * always fits the database.
 */
public final class EventLimits {

    /** Current {@link de.vantrex.skysens.shared.bi.api.EventBatch#schemaVersion()}. */
    public static final int SCHEMA_VERSION = 1;

    /** Most events in one {@code POST /events} batch; more is answered with 413. */
    public static final int MAX_BATCH_EVENTS = 500;
    /** Largest {@code POST /events} body in bytes (1 MiB); more is answered with 413. */
    public static final int MAX_BATCH_BYTES = 1024 * 1024;

    public static final int MAX_TYPE_LENGTH = 64;
    public static final int MAX_KEY_LENGTH = 128;
    public static final int MAX_ISLAND_LENGTH = 64;
    public static final int MAX_ZONE_LENGTH = 64;
    public static final int MAX_SOURCE_LENGTH = 32;
    public static final int MAX_ATTRIBUTES = 16;
    public static final int MAX_ATTRIBUTE_KEY_LENGTH = 64;
    public static final int MAX_ATTRIBUTE_VALUE_LENGTH = 256;
    /** Longest {@link AttributeKeys#PROFILE_NAME} the backend stores; a longer one is ignored. */
    public static final int MAX_PROFILE_NAME_LENGTH = 32;

    /**
     * An {@code occurredAt} further than this in the future of the backend's clock is moved back (the batch's newest
     * event to the receive time, the others by the same amount) and flagged {@code clock_adjusted}. Older events are
     * accepted as they are (the offline queue can hold days).
     */
    public static final long MAX_FUTURE_SKEW_MS = 10 * 60 * 1000L;

    /** Default and maximum page size of {@code GET /events}. */
    public static final int DEFAULT_EVENTS_PAGE = 100;
    public static final int MAX_EVENTS_PAGE = 500;

    /** Default and maximum number of rows of {@code GET /stats/breakdown}. */
    public static final int DEFAULT_BREAKDOWN_ROWS = 100;
    public static final int MAX_BREAKDOWN_ROWS = 1000;

    private EventLimits() {
    }
}
