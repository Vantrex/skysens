package de.vantrex.skysens.backend.query.domain;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/**
 * Series buckets aligned in a time zone (local hours, local midnight, Monday 00:00 local; DST included).
 *
 * <p>The database only groups by {@link #SLICE_SECONDS} UTC slices; the slices are rolled up into local buckets in
 * Java. Every accepted zone offset and DST change is a whole multiple of 15 minutes, so a slice never straddles a local
 * bucket boundary, and no time zone arithmetic has to happen in SQL.
 */
public final class TimeBuckets {

    /** Size of the UTC slices the database groups by. */
    public static final long SLICE_SECONDS = 15 * 60L;

    private static final ZoneId UTC = ZoneId.of("UTC");

    private TimeBuckets() {
    }

    /**
     * A time zone id ({@code Europe/Berlin}, also {@code UTC} or {@code +02:00}); absent = UTC. Unknown ids are a 400,
     * and so are zones whose current offset is not a multiple of 15 minutes (e.g. {@code +01:07}): their events would
     * land in the wrong bucket.
     */
    public static ZoneId zone(String value) {
        if (value == null || value.isBlank()) {
            return UTC;
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(value.trim());
        } catch (DateTimeException e) {
            throw ApiException.invalid(QueryParams.TZ + " must be a time zone id such as Europe/Berlin");
        }
        if (zone.getRules().getOffset(Instant.now()).getTotalSeconds() % SLICE_SECONDS != 0) {
            throw ApiException.invalid(QueryParams.TZ + " must have an offset that is a multiple of 15 minutes");
        }
        return zone;
    }

    /** Start of the local bucket containing {@code instant}, in epoch millis. */
    public static long bucketStart(Instant instant, SeriesBucket bucket, ZoneId zone) {
        ZonedDateTime local = instant.atZone(zone);
        return switch (bucket) {
            // Keeps the offset, so the repeated hour of a DST fall-back stays two buckets.
            case HOUR -> local.truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli();
            case DAY -> local.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
            case WEEK -> local.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .atStartOfDay(zone).toInstant().toEpochMilli();
        };
    }
}
