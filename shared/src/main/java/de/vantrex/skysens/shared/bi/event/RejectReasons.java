package de.vantrex.skysens.shared.bi.event;

/**
 * Values of {@link de.vantrex.skysens.shared.bi.api.RejectedEvent#reason()}. Stable codes: clients may log or count
 * them, never retry a rejected event (retrying won't fix it). New codes may be added.
 */
public final class RejectReasons {

    /** The event is {@code null} in the batch. */
    public static final String MISSING_EVENT = "missing_event";
    /** {@code eventId} is missing or not a canonical UUID. */
    public static final String INVALID_EVENT_ID = "invalid_event_id";
    /** {@code type} is missing, too long or not {@code [a-z0-9_.]}. */
    public static final String INVALID_TYPE = "invalid_type";
    /** {@code kind} is missing or not an {@link EventKind} name. */
    public static final String INVALID_KIND = "invalid_kind";
    /** {@code occurredAt} is missing or not positive. */
    public static final String INVALID_OCCURRED_AT = "invalid_occurred_at";
    /** {@code durationMs} is missing or negative on a SPAN, or present on another kind. */
    public static final String INVALID_DURATION = "invalid_duration";
    /** {@code profileId} is not a canonical UUID. */
    public static final String INVALID_PROFILE_ID = "invalid_profile_id";
    /** {@code sessionId} is missing or not a canonical UUID. */
    public static final String INVALID_SESSION_ID = "invalid_session_id";
    /** {@code island} or {@code zone} is too long or contains a NUL character. */
    public static final String INVALID_LOCATION = "invalid_location";
    /** {@code key} is too long or contains a NUL character. */
    public static final String INVALID_KEY = "invalid_key";
    /** {@code amount} or {@code coins} is NaN or infinite. */
    public static final String INVALID_NUMBER = "invalid_number";
    /** {@code source} is missing, blank, too long or contains a NUL character. */
    public static final String INVALID_SOURCE = "invalid_source";
    /** Too many attributes, or a key/value that is null, empty (key), too long or contains a NUL character. */
    public static final String INVALID_ATTRIBUTES = "invalid_attributes";

    private RejectReasons() {
    }
}
