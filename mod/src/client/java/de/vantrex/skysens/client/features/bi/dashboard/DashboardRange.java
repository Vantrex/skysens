package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import org.jetbrains.annotations.Nullable;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The time range selector: the presets ({@link #PRESETS}) and the custom ranges "last N days" ({@link #lastDays}) and
 * "from - to" ({@link #between}). {@link #SESSION} is the local view from {@code BiSessionCache}; every other range
 * queries the backend with {@link #from} and {@link #to}. Ranges are values: the presets are singletons, custom ranges
 * compare by their fields. Custom dates are local date-times, resolved in the player's time zone when loading.
 */
final class DashboardRange {

    private enum Kind { SESSION, TODAY, WEEK, MONTH, ALL, LAST_DAYS, BETWEEN }

    /** At most this many weeks are drawn in the all-time chart (the totals still cover everything). */
    static final int MAX_ALL_WEEKS = 104;
    /** Longest custom range, in days (at most 105 week bars). */
    static final int MAX_CUSTOM_DAYS = 730;
    /** Custom ranges up to this long are drawn in hours. */
    private static final Duration HOURLY_UP_TO = Duration.ofDays(3);
    /** Custom ranges up to this long are drawn in days, longer ones in weeks. */
    private static final Duration DAILY_UP_TO = Duration.ofDays(120);

    static final DashboardRange SESSION = new DashboardRange(Kind.SESSION, "Session", null, 0, null, null);
    static final DashboardRange TODAY = new DashboardRange(Kind.TODAY, "Today", SeriesBucket.HOUR, 1, null, null);
    static final DashboardRange WEEK = new DashboardRange(Kind.WEEK, "7 days", SeriesBucket.DAY, 7, null, null);
    static final DashboardRange MONTH = new DashboardRange(Kind.MONTH, "30 days", SeriesBucket.DAY, 30, null, null);
    static final DashboardRange ALL = new DashboardRange(Kind.ALL, "All time", SeriesBucket.WEEK, 0, null, null);
    /** The fixed segments of the range bar, in order ("Custom" follows them). */
    static final List<DashboardRange> PRESETS = List.of(SESSION, TODAY, WEEK, MONTH, ALL);

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE dd.MM.", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("dd.MM.", Locale.ROOT);
    /** The date format of the custom range inputs. */
    static final DateTimeFormatter INPUT_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT);

    private final Kind kind;
    private final String label;
    private final @Nullable SeriesBucket bucket;
    private final int days;
    /** {@link Kind#BETWEEN}: local start (inclusive) and end (exclusive). */
    private final @Nullable LocalDateTime start;
    private final @Nullable LocalDateTime end;

    private DashboardRange(Kind kind, String label, @Nullable SeriesBucket bucket, int days,
                           @Nullable LocalDateTime start, @Nullable LocalDateTime end) {
        this.kind = kind;
        this.label = label;
        this.bucket = bucket;
        this.days = days;
        this.start = start;
        this.end = end;
    }

    /** Today and the {@code n - 1} days before it, like the 7 and 30 day presets ({@code 1 <= n <=} {@link #MAX_CUSTOM_DAYS}). */
    static DashboardRange lastDays(int n) {
        if (n < 1 || n > MAX_CUSTOM_DAYS) {
            throw new IllegalArgumentException("days out of range: " + n);
        }
        return new DashboardRange(Kind.LAST_DAYS, "Last " + n + (n == 1 ? " day" : " days"),
                bucketFor(Duration.ofDays(n)), n, null, null);
    }

    /** From {@code start} (inclusive) to {@code end} (exclusive), local date-times; {@code start} must be before {@code end}. */
    static DashboardRange between(LocalDateTime start, LocalDateTime end) {
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("start must be before end");
        }
        return new DashboardRange(Kind.BETWEEN, betweenLabel(start, end), bucketFor(Duration.between(start, end)), 0,
                start, end);
    }

    private static SeriesBucket bucketFor(Duration length) {
        if (length.compareTo(HOURLY_UP_TO) <= 0) {
            return SeriesBucket.HOUR;
        }
        return length.compareTo(DAILY_UP_TO) <= 0 ? SeriesBucket.DAY : SeriesBucket.WEEK;
    }

    /** "03.12.", "03.12. 10:00-14:00", "01.12. - 03.12."; an end at midnight is shown as the day before. */
    private static String betweenLabel(LocalDateTime start, LocalDateTime end) {
        final boolean wholeDays = start.toLocalTime().equals(LocalTime.MIDNIGHT)
                && end.toLocalTime().equals(LocalTime.MIDNIGHT);
        if (wholeDays) {
            final LocalDate last = end.toLocalDate().minusDays(1);
            return last.equals(start.toLocalDate()) ? SHORT_DAY.format(start)
                    : SHORT_DAY.format(start) + " - " + SHORT_DAY.format(last);
        }
        if (start.toLocalDate().equals(end.toLocalDate())) {
            return SHORT_DAY.format(start) + " " + HOUR.format(start) + "-" + HOUR.format(end);
        }
        return SHORT_DAY.format(start) + " " + HOUR.format(start) + " - " + SHORT_DAY.format(end) + " "
                + HOUR.format(end);
    }

    /** Short name for the range bar and KPI notes. */
    String label() {
        return label;
    }

    /** For running text: "today", "the last 14 days", "01.12.2026 - 03.12.2026". */
    String phrase() {
        return switch (kind) {
            case SESSION, TODAY, ALL -> label.toLowerCase(Locale.ROOT);
            case WEEK, MONTH, LAST_DAYS -> "the last " + days + (days == 1 ? " day" : " days");
            case BETWEEN -> {
                final LocalDateTime s = Objects.requireNonNull(start);
                final LocalDateTime e = Objects.requireNonNull(end);
                if (s.toLocalTime().equals(LocalTime.MIDNIGHT) && e.toLocalTime().equals(LocalTime.MIDNIGHT)) {
                    final LocalDate last = e.toLocalDate().minusDays(1);
                    yield last.equals(s.toLocalDate()) ? INPUT_DATE.format(s)
                            : INPUT_DATE.format(s) + " - " + INPUT_DATE.format(last);
                }
                yield INPUT_DATE.format(s) + " " + HOUR.format(s) + " - " + INPUT_DATE.format(e) + " " + HOUR.format(e);
            }
        };
    }

    boolean local() {
        return kind == Kind.SESSION;
    }

    /** All time (the only range that shows the legacy import as "Before BI"). */
    boolean allTime() {
        return kind == Kind.ALL;
    }

    /** A range entered by the player ("Custom" in the range bar). */
    boolean custom() {
        return kind == Kind.LAST_DAYS || kind == Kind.BETWEEN;
    }

    /** Whether the range has an end before now ({@link #between}); all others run up to now. */
    boolean ends() {
        return kind == Kind.BETWEEN;
    }

    /** {@link #lastDays}: N, else 0. */
    int customDays() {
        return kind == Kind.LAST_DAYS ? days : 0;
    }

    /** {@link #between}: the local start, else null. */
    @Nullable LocalDateTime start() {
        return start;
    }

    /** {@link #between}: the local end (exclusive), else null. */
    @Nullable LocalDateTime end() {
        return end;
    }

    @Nullable SeriesBucket bucket() {
        return bucket;
    }

    /** Start of the range in {@code zone} (inclusive), or null for all time / the session. */
    @Nullable Long from(long now, ZoneId zone) {
        if (kind == Kind.BETWEEN) {
            return Objects.requireNonNull(start).atZone(zone).toInstant().toEpochMilli();
        }
        if (days <= 0) {
            return null;
        }
        final LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        return today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** End of the range in {@code zone} (exclusive), or null when it runs up to now. */
    @Nullable Long to(ZoneId zone) {
        return kind == Kind.BETWEEN ? Objects.requireNonNull(end).atZone(zone).toInstant().toEpochMilli() : null;
    }

    /**
     * Where the chart's last bucket ends: the end of today (the rest of today is drawn as future); all time: the end of
     * this week; from - to: the end of the bucket holding the range's end.
     */
    long gridEnd(long now, ZoneId zone) {
        final ZonedDateTime current = Instant.ofEpochMilli(now).atZone(zone);
        return switch (kind) {
            case ALL -> bucketStart(current, SeriesBucket.WEEK).plusWeeks(1).toInstant().toEpochMilli();
            case BETWEEN -> bucketEnd(Objects.requireNonNull(to(zone)) - 1, Objects.requireNonNull(bucket), zone);
            default -> current.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        };
    }

    /** End (exclusive) of the bucket that holds {@code time}. */
    static long bucketEnd(long time, SeriesBucket bucket, ZoneId zone) {
        return next(bucketStart(Instant.ofEpochMilli(time).atZone(zone), bucket), bucket).toInstant().toEpochMilli();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DashboardRange other && kind == other.kind && days == other.days
                && Objects.equals(start, other.start) && Objects.equals(end, other.end);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, days, start, end);
    }

    @Override
    public String toString() {
        return label;
    }

    // ------------------------------------------------------------------ input of a custom range

    /** A parsed custom range, or why the input is not one. */
    record Parsed(@Nullable DashboardRange range, @Nullable String error) {
        static Parsed ok(DashboardRange range) {
            return new Parsed(range, null);
        }

        static Parsed fail(String error) {
            return new Parsed(null, error);
        }
    }

    /** "Last N days" from the player's input. */
    static Parsed parseLastDays(String input) {
        final String text = input.trim();
        if (text.isEmpty() || text.length() > 4 || !text.chars().allMatch(Character::isDigit)) {
            return Parsed.fail("Enter a number of days from 1 to " + MAX_CUSTOM_DAYS + ".");
        }
        final int n = Integer.parseInt(text);
        if (n < 1 || n > MAX_CUSTOM_DAYS) {
            return Parsed.fail("Enter a number of days from 1 to " + MAX_CUSTOM_DAYS + ".");
        }
        return Parsed.ok(lastDays(n));
    }

    /**
     * "From - to" from the player's input: dates as {@code dd.MM.yyyy} (or {@code yyyy-MM-dd}), times as {@code HH:mm}
     * and optional. Without a time the range starts at the start of the from day and ends at the end of the to day.
     */
    static Parsed parseBetween(String fromDate, String fromTime, String toDate, String toTime, LocalDateTime now) {
        final LocalDate fd = parseDate(fromDate);
        if (fd == null) {
            return Parsed.fail(fromDate.isBlank() ? "Enter a from date." : "From date: use dd.mm.yyyy.");
        }
        final LocalDate td = parseDate(toDate);
        if (td == null) {
            return Parsed.fail(toDate.isBlank() ? "Enter a to date." : "To date: use dd.mm.yyyy.");
        }
        final LocalTime ft = fromTime.isBlank() ? LocalTime.MIDNIGHT : parseTime(fromTime);
        if (ft == null) {
            return Parsed.fail("From time: use hh:mm, or leave it empty.");
        }
        final LocalTime tt = toTime.isBlank() ? LocalTime.MIDNIGHT : parseTime(toTime);
        if (tt == null) {
            return Parsed.fail("To time: use hh:mm, or leave it empty.");
        }
        final LocalDateTime start = fd.atTime(ft);
        final LocalDateTime end = toTime.isBlank() ? td.plusDays(1).atStartOfDay() : td.atTime(tt);
        if (fd.getYear() < 2000 || td.getYear() > 9998) {
            return Parsed.fail("Pick dates between the year 2000 and 9998.");
        }
        if (!start.isBefore(end)) {
            return Parsed.fail("From must be before to.");
        }
        if (!start.isBefore(now)) {
            return Parsed.fail("The range starts in the future.");
        }
        if (Duration.between(start, end).compareTo(Duration.ofDays(MAX_CUSTOM_DAYS)) > 0) {
            return Parsed.fail("At most " + MAX_CUSTOM_DAYS + " days. Use All time for more.");
        }
        return Parsed.ok(between(start, end));
    }

    private static @Nullable LocalDate parseDate(String input) {
        final String text = input.trim();
        try {
            if (text.matches("\\d{4}-\\d{1,2}-\\d{1,2}")) {
                final String[] p = text.split("-");
                return LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            }
            if (text.matches("\\d{1,2}\\.\\d{1,2}\\.\\d{4}")) {
                final String[] p = text.split("\\.");
                return LocalDate.of(Integer.parseInt(p[2]), Integer.parseInt(p[1]), Integer.parseInt(p[0]));
            }
        } catch (DateTimeException e) {
            return null; // 31.02., month 13, ...
        }
        return null;
    }

    private static @Nullable LocalTime parseTime(String input) {
        final String text = input.trim();
        if (!text.matches("\\d{1,2}(:\\d{2})?")) {
            return null;
        }
        final String[] p = text.split(":");
        final int hour = Integer.parseInt(p[0]);
        final int minute = p.length > 1 ? Integer.parseInt(p[1]) : 0;
        if (hour > 23 || minute > 59) {
            return null;
        }
        return LocalTime.of(hour, minute);
    }

    // ------------------------------------------------------------------ chart grid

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
