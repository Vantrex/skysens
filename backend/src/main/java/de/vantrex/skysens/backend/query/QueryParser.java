package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * Parses query parameters, which controllers take as strings so every malformed value becomes a 400
 * {@code invalid_request} with a clear message instead of a framework error.
 */
public final class QueryParser {

    private static final ZoneId UTC = ZoneId.of("UTC");

    private QueryParser() {
    }

    public static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCodes.INVALID_REQUEST, message);
    }

    /** A canonical UUID. */
    public static UUID uuid(String name, String value) {
        if (!EventValidator.isUuid(value)) {
            throw invalid(name + " must be a UUID");
        }
        return UUID.fromString(value);
    }

    /** {@code null}/blank = any profile, {@link QueryParams#PROFILE_UNKNOWN} = events without profile, else a UUID. */
    public static ProfileFilter profile(String value) {
        if (value == null || value.isBlank()) {
            return ProfileFilter.ANY;
        }
        if (QueryParams.PROFILE_UNKNOWN.equalsIgnoreCase(value)) {
            return ProfileFilter.UNKNOWN;
        }
        return new ProfileFilter.Id(uuid(QueryParams.PROFILE, value));
    }

    /** Epoch millis, or {@code null} if absent. */
    public static Instant instant(String name, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.ofEpochMilli(Long.parseLong(value.trim()));
        } catch (NumberFormatException | java.time.DateTimeException e) {
            throw invalid(name + " must be epoch milliseconds");
        }
    }

    /**
     * A time zone id ({@code Europe/Berlin}, also {@code UTC} or {@code +02:00}); absent = UTC. Unknown ids are a 400.
     */
    public static ZoneId zone(String value) {
        if (value == null || value.isBlank()) {
            return UTC;
        }
        try {
            return ZoneId.of(value.trim());
        } catch (java.time.DateTimeException e) {
            throw invalid(QueryParams.TZ + " must be a time zone id such as Europe/Berlin");
        }
    }

    /** Checks {@code from < to} when both are given. */
    public static void range(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw invalid("from must be before to");
        }
    }

    /** The {@code types} list: entries ending in '.' are prefixes, others exact types. */
    public static List<EventScope.TypeFilter> types(String value) {
        List<EventScope.TypeFilter> filters = new ArrayList<>();
        if (value == null || value.isBlank()) {
            return filters;
        }
        for (String entry : value.split(",")) {
            String type = entry.trim();
            if (type.isEmpty()) {
                continue;
            }
            if (!EventValidator.isValidType(type)) {
                throw invalid("types contains an invalid type: " + type);
            }
            filters.add(new EventScope.TypeFilter(type, type.endsWith(".")));
        }
        if (filters.size() > 32) {
            throw invalid("types has more than 32 entries");
        }
        return filters;
    }

    /** One required exact type. */
    public static String type(String value) {
        if (value == null || value.isBlank()) {
            throw invalid(QueryParams.TYPE + " is required");
        }
        if (!EventValidator.isValidType(value)) {
            throw invalid(QueryParams.TYPE + " is not a valid type");
        }
        return value;
    }

    /** An enum constant by case-insensitive name, or {@code fallback} if absent. */
    public static <E extends Enum<E>> E enumValue(String name, String value, Class<E> type, E fallback) {
        if (value == null || value.isBlank()) {
            if (fallback == null) {
                throw invalid(name + " is required");
            }
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid(name + " must be one of " + java.util.Arrays.toString(type.getEnumConstants()));
        }
    }

    /** A positive int up to {@code max}, or {@code fallback} if absent. */
    public static int limit(String value, int fallback, int max) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            int limit = Integer.parseInt(value.trim());
            if (limit >= 1 && limit <= max) {
                return limit;
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw invalid(QueryParams.LIMIT + " must be between 1 and " + max);
    }
}
