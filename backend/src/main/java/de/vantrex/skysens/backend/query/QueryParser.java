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
    /** 9999-12-31T23:59:59.999Z, the last millisecond every supported database stores. */
    private static final long MAX_EPOCH_MILLI = 253_402_300_799_999L;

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
            long millis = Long.parseLong(value.trim());
            if (isStorableEpochMilli(millis)) {
                return Instant.ofEpochMilli(millis);
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw invalid(name + " must be epoch milliseconds between 0 and " + MAX_EPOCH_MILLI);
    }

    /**
     * Whether {@code millis} is a time every supported database can hold as a timestamp (1970 to the end of year
     * 9999). Anything else in a query parameter or cursor is a 400, not a database error.
     */
    public static boolean isStorableEpochMilli(long millis) {
        return millis >= 0 && millis <= MAX_EPOCH_MILLI;
    }

    /**
     * A time zone id ({@code Europe/Berlin}, also {@code UTC} or {@code +02:00}); absent = UTC. Unknown ids are a 400,
     * and so are zones whose current offset is not a multiple of 15 minutes (e.g. {@code +01:07}): the series query
     * groups by 15-minute UTC slices ({@link StatsRepository#series}) and would put events into the wrong bucket.
     */
    public static ZoneId zone(String value) {
        if (value == null || value.isBlank()) {
            return UTC;
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(value.trim());
        } catch (java.time.DateTimeException e) {
            throw invalid(QueryParams.TZ + " must be a time zone id such as Europe/Berlin");
        }
        if (zone.getRules().getOffset(Instant.now()).getTotalSeconds() % StatsRepository.SLICE_SECONDS != 0) {
            throw invalid(QueryParams.TZ + " must have an offset that is a multiple of 15 minutes");
        }
        return zone;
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

    private static final java.util.regex.Pattern ATTR_NAME =
            java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}");
    private static final java.util.regex.Pattern ATTR_VALUE =
            java.util.regex.Pattern.compile("[A-Za-z0-9 _.:;,+-]{1,128}");

    /** {@code name:value} of {@link QueryParams#ATTR}, or {@code null} if absent. */
    public static EventScope.Attribute attribute(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        int colon = value.indexOf(':');
        if (colon > 0) {
            String name = value.substring(0, colon);
            String attrValue = value.substring(colon + 1);
            if (ATTR_NAME.matcher(name).matches() && ATTR_VALUE.matcher(attrValue).matches()) {
                return new EventScope.Attribute(name, attrValue);
            }
        }
        throw invalid(QueryParams.ATTR + " must be <name>:<value> (letters, digits, space and _ . : ; , + -)");
    }

    /** {@code true}/{@code false} (case-insensitive), {@code false} if absent. */
    public static boolean flag(String name, String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw invalid(name + " must be true or false");
        };
    }
}
