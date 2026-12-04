package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.persistence.RepositoryRegistry;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** The last custom ranges the player applied in the dashboard (max {@link #MAX}), kept in {@link RecentRangesRepository}. */
final class RecentRanges {

    static final int MAX = 5;

    private RecentRanges() {
    }

    /** The saved ranges, newest first. Entries that can't be read (hand-edited file) are skipped. */
    static List<DashboardRange> list() {
        final RecentRangesRepository repo = RepositoryRegistry.RECENT_RANGES_REPOSITORY;
        final List<DashboardRange> out = new ArrayList<>();
        if (repo == null || repo.ranges == null) {
            return out;
        }
        for (RecentRangesRepository.Entry e : repo.ranges) {
            final DashboardRange r = e == null ? null : toRange(e);
            if (r != null && !out.contains(r) && out.size() < MAX) {
                out.add(r);
            }
        }
        return out;
    }

    /** Puts an applied range at the top; presets are ignored, an equal earlier entry moves up. Saves right away. */
    static void record(DashboardRange range) {
        final RecentRangesRepository repo = RepositoryRegistry.RECENT_RANGES_REPOSITORY;
        if (repo == null || !range.custom()) {
            return;
        }
        final List<DashboardRange> next = list();
        next.remove(range);
        next.add(0, range);
        final List<RecentRangesRepository.Entry> entries = new ArrayList<>();
        for (DashboardRange r : next.subList(0, Math.min(MAX, next.size()))) {
            entries.add(toEntry(r));
        }
        repo.ranges = entries;
        RepositoryRegistry.saveRepository(repo);
    }

    private static RecentRangesRepository.Entry toEntry(DashboardRange r) {
        final RecentRangesRepository.Entry e = new RecentRangesRepository.Entry();
        if (r.customDays() > 0) {
            e.days = r.customDays();
        } else {
            e.from = r.start().toString();
            e.to = r.end().toString();
        }
        return e;
    }

    private static DashboardRange toRange(RecentRangesRepository.Entry e) {
        try {
            if (e.days > 0) {
                return DashboardRange.lastDays(e.days);
            }
            if (e.from != null && e.to != null) {
                return DashboardRange.between(LocalDateTime.parse(e.from), LocalDateTime.parse(e.to));
            }
        } catch (IllegalArgumentException | DateTimeParseException ignored) {
            // out of range or garbled: skip the entry
        }
        return null;
    }
}
