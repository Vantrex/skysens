package de.vantrex.skysens.backend.common.validation;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/**
 * Parses request values that web adapters take as strings, so every malformed value becomes a 400
 * {@code invalid_request} with a clear message instead of a framework error. Values with a domain meaning (profile
 * filter, type filters, time zone) are parsed by their domain types.
 */
public final class Params {

    /** 9999-12-31T23:59:59.999Z, the last millisecond the database stores as a timestamp. */
    private static final long MAX_EPOCH_MILLI = 253_402_300_799_999L;

    private Params() {
    }

    /** A canonical UUID. */
    public static UUID uuid(String name, String value) {
        if (!EventValidator.isUuid(value)) {
            throw ApiException.invalid(name + " must be a UUID");
        }
        return UUID.fromString(value);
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
        throw ApiException.invalid(name + " must be epoch milliseconds between 0 and " + MAX_EPOCH_MILLI);
    }

    /**
     * Whether {@code millis} is a time the database can hold as a timestamp (1970 to the end of year 9999). Anything
     * else in a query parameter or cursor is a 400, not a database error.
     */
    public static boolean isStorableEpochMilli(long millis) {
        return millis >= 0 && millis <= MAX_EPOCH_MILLI;
    }

    /** Checks {@code from < to} when both are given. */
    public static void range(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.invalid("from must be before to");
        }
    }

    /** An enum constant by case-insensitive name, or {@code fallback} if absent. */
    public static <E extends Enum<E>> E enumValue(String name, String value, Class<E> type, E fallback) {
        if (value == null || value.isBlank()) {
            if (fallback == null) {
                throw ApiException.invalid(name + " is required");
            }
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.invalid(name + " must be one of " + Arrays.toString(type.getEnumConstants()));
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
        throw ApiException.invalid(QueryParams.LIMIT + " must be between 1 and " + max);
    }

    /** {@code true}/{@code false} (case-insensitive), {@code false} if absent. */
    public static boolean flag(String name, String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw ApiException.invalid(name + " must be true or false");
        };
    }
}
