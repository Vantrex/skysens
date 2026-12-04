package de.vantrex.skysens.backend.premium.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Legacy uniform scale, remove after T060: counts, per UTC day, the accepted {@code PUT /me/player-scale} calls in
 * the old format (only {@code scale}, builds before T058) next to the per-axis ones, and how many different players
 * sent the old format. Memory only: one log line per day ({@code Legacy player-scale usage ...}), no database write
 * per request, no UUIDs or names kept: players are only remembered as a salted hash that exists until the day ends
 * (the salt is random per process and never stored). Counts restart with the backend; the partial day is logged on
 * shutdown (and marked {@code partial=true}), so a deploy does not lose it.
 * <p>
 * Reads of the public list are counted per day and mod version (T065, header {@code X-SkySens-Version}); builds
 * before T065 send none and count as {@code none}. A value that is not 1-32 of {@code [0-9A-Za-z.+_-]}, or a version
 * beyond {@link #MAX_VERSIONS} distinct ones per day, counts as {@code other}.
 */
final class LegacyScaleUsage {

    private static final Logger LOG = LoggerFactory.getLogger(LegacyScaleUsage.class);

    private final Clock clock;
    private final long salt = ThreadLocalRandom.current().nextLong();
    private LocalDate day;
    private long legacyPuts;
    private long axisPuts;
    private final Set<Long> legacyPlayers = new HashSet<>();
    /** Public list reads of the day by mod version ({@link #NONE}, {@link #OTHER}), T065. */
    private final Map<String, Long> reads = new TreeMap<>();

    static final String NONE = "none";
    static final String OTHER = "other";
    /** Distinct versions counted per day; further ones are {@link #OTHER}, so a client can't grow the map. */
    static final int MAX_VERSIONS = 20;
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z.+_-]{1,32}");

    LegacyScaleUsage(Clock clock) {
        this.clock = clock;
        this.day = today();
    }

    /** Records one accepted share. */
    synchronized void record(UUID player, boolean legacy) {
        rollOver();
        if (legacy) {
            legacyPuts++;
            legacyPlayers.add((player.getMostSignificantBits() ^ salt) * 31 + (player.getLeastSignificantBits() ^ salt));
        } else {
            axisPuts++;
        }
    }

    /** Records one read of the public list by a client that sent {@code modVersion} (null: no header). */
    synchronized void recordRead(String modVersion) {
        rollOver();
        String key = modVersion == null ? NONE : VERSION.matcher(modVersion).matches() ? modVersion : OTHER;
        if (!reads.containsKey(key) && reads.size() >= MAX_VERSIONS) {
            key = OTHER;
        }
        reads.merge(key, 1L, Long::sum);
    }

    synchronized Map<String, Long> reads() {
        return new TreeMap<>(reads);
    }

    /** Logs and resets the counts when a new UTC day has begun. Called by a timer, and by {@link #record}. */
    synchronized void rollOver() {
        LocalDate now = today();
        if (now.isAfter(day)) {
            log(false);
            day = now;
            legacyPuts = 0;
            axisPuts = 0;
            legacyPlayers.clear();
            reads.clear();
        }
    }

    /** Logs the day so far, at shutdown. */
    synchronized void flush() {
        log(true);
    }

    synchronized long legacyPuts() {
        return legacyPuts;
    }

    synchronized long axisPuts() {
        return axisPuts;
    }

    synchronized int legacyPlayers() {
        return legacyPlayers.size();
    }

    private void log(boolean partial) {
        if (!reads.isEmpty()) {
            LOG.info("Player-scale list reads day={} byVersion={} partial={}", day, reads, partial);
        }
        if (legacyPuts == 0 && axisPuts == 0 && !partial) {
            return;
        }
        LOG.info("Legacy player-scale usage day={} legacyPuts={} legacyPlayers={} axisPuts={} partial={}",
                day, legacyPuts, legacyPlayers.size(), axisPuts, partial);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
