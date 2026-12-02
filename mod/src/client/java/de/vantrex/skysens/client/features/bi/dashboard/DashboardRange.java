package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import org.jetbrains.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The time range selector. {@link #SESSION} is the local view from {@code BiSessionCache}; the others query the backend. */
enum DashboardRange {
    SESSION("Session", null, 0),
    TODAY("Today", SeriesBucket.HOUR, 1),
    WEEK("7 days", SeriesBucket.DAY, 7),
    MONTH("30 days", SeriesBucket.DAY, 30),
    ALL("All time", SeriesBucket.WEEK, 0);

    /** At most this many weeks are drawn in the all-time chart (the totals still cover everything). */
    static final int MAX_ALL_WEEKS = 104;

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE dd.MM.", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("dd.MM.", Locale.ROOT);

    private final String label;
    private final @Nullable SeriesBucket bucket;
    private final int days;

    DashboardRange(String label, @Nullable SeriesBucket bucket, int days) {
        this.label = label;
        this.bucket = bucket;
        this.days = days;
    }

    String label() {
        return label;
    }

    boolean local() {
        return this == SESSION;
    }

    @Nullable SeriesBucket bucket() {
        return bucket;
    }

    /** Start of the range in {@code zone} (inclusive), or null for all time / the session. */
    @Nullable Long from(long now, ZoneId zone) {
        if (days <= 0) {
            return null;
        }
        final LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        return today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** Where the chart's last bucket ends: the end of today (the rest of today is drawn as future). */
    long gridEnd(long now, ZoneId zone) {
        final ZonedDateTime current = Instant.ofEpochMilli(now).atZone(zone);
        return switch (this) {
            case ALL -> bucketStart(current, SeriesBucket.WEEK).plusWeeks(1).toInstant().toEpochMilli();
            default -> current.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        };
    }

    /** Bucket starts from {@code from} (aligned down) to {@code end} (exclusive), plus {@code end} itself. */
    static List<Long> grid(long from, long end, SeriesBucket bucket, ZoneId zone) {
        final List<Long> starts = new ArrayList<>();
        ZonedDateTime at = bucketStart(Instant.ofEpochMilli(from).atZone(zone), bucket);
        while (at.toInstant().toEpochMilli() < end && starts.size() < 2000) {
            starts.add(at.toInstant().toEpochMilli());
            at = next(at, bucket);
        }
        starts.add(Math.max(end, at.toInstant().toEpochMilli()));
        return starts;
    }

    static ZonedDateTime bucketStart(ZonedDateTime time, SeriesBucket bucket) {
        return switch (bucket) {
            case HOUR -> time.truncatedTo(ChronoUnit.HOURS);
            case DAY -> time.toLocalDate().atStartOfDay(time.getZone());
            case WEEK -> time.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .atStartOfDay(time.getZone());
        };
    }

    private static ZonedDateTime next(ZonedDateTime at, SeriesBucket bucket) {
        return switch (bucket) {
            // plusHours runs on the instant time line: the repeated hour of a fall-back is two buckets
            case HOUR -> at.plusHours(1);
            case DAY -> at.toLocalDate().plusDays(1).atStartOfDay(at.getZone());
            case WEEK -> at.toLocalDate().plusWeeks(1).atStartOfDay(at.getZone());
        };
    }

    /** Axis label of a bucket. */
    static String axisLabel(long start, SeriesBucket bucket, ZoneId zone) {
        final ZonedDateTime time = Instant.ofEpochMilli(start).atZone(zone);
        return switch (bucket) {
            case HOUR -> HOUR.format(time);
            case DAY, WEEK -> SHORT_DAY.format(time);
        };
    }

    /** Tooltip title of a bucket. */
    static String tooltipLabel(long start, long end, SeriesBucket bucket, ZoneId zone) {
        final ZonedDateTime from = Instant.ofEpochMilli(start).atZone(zone);
        final ZonedDateTime to = Instant.ofEpochMilli(end).atZone(zone);
        return switch (bucket) {
            case HOUR -> DAY.format(from) + " " + HOUR.format(from) + "-" + HOUR.format(to);
            case DAY -> DAY.format(from);
            case WEEK -> "Week of " + DAY.format(from);
        };
    }
}
