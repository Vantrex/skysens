package de.vantrex.skysens.shared.bi.event;

import de.vantrex.skysens.shared.bi.api.EventDto;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Shape check of one {@link EventDto}, used by the mod before queueing and by the backend on ingest, so both agree on
 * what is valid. Pure and thread-safe. It checks the shape, not the type list: an unknown but well-formed type is
 * valid (see {@code docs/architecture/bi.md#type-naming-rules}).
 */
public final class EventValidator {

    private static final Pattern TYPE = Pattern.compile("[a-z0-9_.]+");
    private static final Pattern UUID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private EventValidator() {
    }

    /** The first problem of the event as a {@link RejectReasons} code, or empty if it is valid. */
    public static Optional<String> validate(EventDto event) {
        if (event == null) {
            return Optional.of(RejectReasons.MISSING_EVENT);
        }
        if (!isUuid(event.eventId())) {
            return Optional.of(RejectReasons.INVALID_EVENT_ID);
        }
        if (!isValidType(event.type())) {
            return Optional.of(RejectReasons.INVALID_TYPE);
        }
        Optional<EventKind> kind = EventKind.parse(event.kind());
        if (kind.isEmpty()) {
            return Optional.of(RejectReasons.INVALID_KIND);
        }
        if (event.occurredAt() == null || event.occurredAt() <= 0) {
            return Optional.of(RejectReasons.INVALID_OCCURRED_AT);
        }
        if (kind.get() == EventKind.SPAN
                ? event.durationMs() == null || event.durationMs() < 0
                : event.durationMs() != null) {
            return Optional.of(RejectReasons.INVALID_DURATION);
        }
        if (event.profileId() != null && !isUuid(event.profileId())) {
            return Optional.of(RejectReasons.INVALID_PROFILE_ID);
        }
        if (!isUuid(event.sessionId())) {
            return Optional.of(RejectReasons.INVALID_SESSION_ID);
        }
        if (tooLong(event.island(), EventLimits.MAX_ISLAND_LENGTH) || tooLong(event.zone(), EventLimits.MAX_ZONE_LENGTH)
                || hasNul(event.island()) || hasNul(event.zone())) {
            return Optional.of(RejectReasons.INVALID_LOCATION);
        }
        if (tooLong(event.key(), EventLimits.MAX_KEY_LENGTH) || hasNul(event.key())) {
            return Optional.of(RejectReasons.INVALID_KEY);
        }
        if (!isFiniteOrNull(event.amount()) || !isFiniteOrNull(event.coins())) {
            return Optional.of(RejectReasons.INVALID_NUMBER);
        }
        if (event.source() == null || event.source().isBlank() || tooLong(event.source(), EventLimits.MAX_SOURCE_LENGTH)
                || hasNul(event.source())) {
            return Optional.of(RejectReasons.INVALID_SOURCE);
        }
        if (!validAttributes(event.attributes())) {
            return Optional.of(RejectReasons.INVALID_ATTRIBUTES);
        }
        return Optional.empty();
    }

    /** Whether {@code type} is a well-formed event type: 1-64 chars of {@code [a-z0-9_.]}. */
    public static boolean isValidType(String type) {
        return type != null && !type.isEmpty() && type.length() <= EventLimits.MAX_TYPE_LENGTH
                && TYPE.matcher(type).matches();
    }

    /**
     * Whether {@code value} is a UUID in the canonical 8-4-4-4-12 hex form. Stricter than {@link java.util.UUID#fromString},
     * which also accepts forms like {@code 1-1-1-1-1}.
     */
    public static boolean isUuid(String value) {
        return value != null && value.length() == 36 && UUID.matcher(value).matches();
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    /** A NUL character can't be stored in a PostgreSQL text column, so it is rejected like an overlong value. */
    private static boolean hasNul(String value) {
        return value != null && value.indexOf('\0') >= 0;
    }

    private static boolean isFiniteOrNull(Double value) {
        return value == null || Double.isFinite(value);
    }

    private static boolean validAttributes(Map<String, String> attributes) {
        if (attributes == null) {
            return true;
        }
        if (attributes.size() > EventLimits.MAX_ATTRIBUTES) {
            return false;
        }
        for (Map.Entry<String, String> entry : attributes.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || key.isEmpty() || key.length() > EventLimits.MAX_ATTRIBUTE_KEY_LENGTH
                    || value == null || value.length() > EventLimits.MAX_ATTRIBUTE_VALUE_LENGTH
                    || hasNul(key) || hasNul(value)) {
                return false;
            }
        }
        return true;
    }
}
