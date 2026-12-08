package de.vantrex.skysens.backend.patchradar.application.service;

import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery;
import de.vantrex.skysens.backend.patchradar.application.port.out.ForumSource;
import de.vantrex.skysens.backend.patchradar.application.port.out.ItemNamesSource;
import de.vantrex.skysens.backend.patchradar.application.port.out.PatchNoteStore;
import de.vantrex.skysens.backend.patchradar.domain.FeedItem;
import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.ItemMatcher;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.PatchRadarRules;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The patch radar's poller and the stored notes' query (docs/architecture/patch-radar.md).
 *
 * <p>Each feed is requested every {@link PatchRadarProperties#interval()} with {@code If-Modified-Since}; a failure
 * doubles the wait up to {@link PatchRadarProperties#maxBackoff()}. New threads by the Hypixel Team are queued, and
 * their thread pages are read one at a time, at least {@link PatchRadarProperties#threadGap()} apart, newest first.
 * A thread page that keeps failing is stored from the feed's cut-off copy, marked incomplete, and asked again every
 * {@link PatchRadarProperties#incompleteRetry()} while the feed still lists it.
 *
 * <p>Items are matched against the names in the prices feature's catalog. When the catalog changes (new items
 * released), every stored note is matched again, so an alpha note gains the items once they exist.
 */
@Service
public class PatchRadarService implements PatchNotesQuery {

    private static final Logger LOG = LoggerFactory.getLogger(PatchRadarService.class);

    private final ForumSource forum;
    private final PatchNoteStore store;
    private final PriceFeedQuery priceFeeds;
    private final ItemNamesSource itemNames;
    private final PatchRadarProperties properties;
    private final Clock clock;

    private final Map<PatchSource, FeedState> feeds = new EnumMap<>(PatchSource.class);
    /** Threads waiting for their page, by thread id. Only under the service's lock. */
    private final Map<Long, Pending> pending = new LinkedHashMap<>();
    /** When the page of an incomplete note was last asked for. Only under the service's lock. */
    private final Map<Long, Instant> incompleteTried = new HashMap<>();
    private Instant nextThreadAt = Instant.MIN;
    private boolean threadsFailing;

    private volatile ItemMatcher matcher = ItemMatcher.empty();
    private String matcherEtag;

    /** Bumped whenever stored notes or the item names change; a cache loaded under an older value is dropped. */
    private final AtomicLong generation = new AtomicLong();
    private volatile Recent recent;

    public PatchRadarService(ForumSource forum, PatchNoteStore store, PriceFeedQuery priceFeeds,
            ItemNamesSource itemNames, PatchRadarProperties properties, Clock clock) {
        this.forum = forum;
        this.store = store;
        this.priceFeeds = priceFeeds;
        this.itemNames = itemNames;
        this.properties = properties;
        this.clock = clock;
        for (PatchSource source : PatchSource.values()) {
            feeds.put(source, new FeedState());
        }
    }

    /** The scheduler. Off when {@code skysens.patch-radar.enabled} is false (tests call {@link #poll()}). */
    @Scheduled(initialDelayString = "PT20S", fixedDelayString = "PT5S")
    public void tick() {
        if (properties.enabled()) {
            poll();
        }
    }

    /** One round: match again if the item names changed, request the feeds that are due, read one thread page. */
    public synchronized void poll() {
        refreshMatcher();
        for (PatchSource source : PatchSource.values()) {
            FeedState state = feeds.get(source);
            if (!clock.instant().isBefore(state.nextAt)) {
                pollFeed(source, state);
            }
        }
        readNextThread();
    }

    // ---- feeds

    private void pollFeed(PatchSource source, FeedState state) {
        Instant now = clock.instant();
        FeedResult result;
        try {
            result = forum.feed(source, state.lastModified);
        } catch (ForumException e) {
            feedFailed(source, state, now, e.getMessage());
            return;
        } catch (RuntimeException e) {
            feedFailed(source, state, now, e.getClass().getSimpleName());
            return;
        }
        state.failures = 0;
        state.nextAt = now.plus(properties.interval());
        if (state.failing) {
            state.failing = false;
            LOG.info("Patch radar: the {} feed works again", source);
        }
        if (result.lastModified() != null) {
            state.lastModified = result.lastModified();
        }
        if (result.notModified()) {
            return;
        }
        List<FeedItem> official = result.items().stream()
                .filter(FeedItem::official)
                .filter(item -> PatchRadarRules.threadUrl(item.url()))
                .toList();
        if (official.isEmpty()) {
            return;
        }
        Map<Long, Boolean> stored = store.stored(official.stream().map(FeedItem::threadId).toList());
        for (FeedItem item : official) {
            Boolean complete = stored.get(item.threadId());
            if (pending.containsKey(item.threadId())) {
                continue;
            }
            if (complete == null) {
                pending.put(item.threadId(), new Pending(item, false));
            } else if (!complete) {
                Instant tried = incompleteTried.get(item.threadId());
                if (tried == null || !now.isBefore(tried.plus(properties.incompleteRetry()))) {
                    pending.put(item.threadId(), new Pending(item, true));
                }
            }
        }
    }

    private void feedFailed(PatchSource source, FeedState state, Instant now, String reason) {
        state.failures++;
        Duration wait = properties.interval().multipliedBy(1L << Math.min(state.failures, 10));
        if (wait.compareTo(properties.maxBackoff()) > 0) {
            wait = properties.maxBackoff();
        }
        state.nextAt = now.plus(wait);
        if (!state.failing) {
            state.failing = true;
            LOG.warn("Patch radar: the {} feed failed ({}); next try in {}", source, reason, wait);
        } else {
            LOG.debug("Patch radar: the {} feed failed again ({}); next try in {}", source, reason, wait);
        }
    }

    // ---- thread pages

    private void readNextThread() {
        Instant now = clock.instant();
        if (now.isBefore(nextThreadAt)) {
            return;
        }
        Optional<Pending> next = pending.values().stream()
                .filter(p -> !now.isBefore(p.nextAt))
                .max(Comparator.comparing((Pending p) -> p.item.publishedAt())
                        .thenComparingLong(p -> p.item.threadId()));
        if (next.isEmpty()) {
            return;
        }
        Pending p = next.get();
        FeedItem item = p.item;
        nextThreadAt = now.plus(properties.threadGap());
        List<NoteLine> lines;
        try {
            lines = forum.threadLines(item.url());
        } catch (RuntimeException e) {
            threadFailed(p, now, e instanceof ForumException ? e.getMessage() : e.getClass().getSimpleName());
            return;
        }
        pending.remove(item.threadId());
        incompleteTried.remove(item.threadId());
        if (threadsFailing) {
            threadsFailing = false;
            LOG.info("Patch radar: thread pages work again");
        }
        PatchNote note = save(item, now, true, lines);
        LOG.info("Patch radar: {} note {} \"{}\" stored, {} lines, {} items", item.source(), item.threadId(),
                item.title(), note.lines().size(), countItems(note));
    }

    private void threadFailed(Pending p, Instant now, String reason) {
        FeedItem item = p.item;
        p.attempts++;
        if (!threadsFailing) {
            threadsFailing = true;
            LOG.warn("Patch radar: thread page of {} {} failed ({})", item.source(), item.threadId(), reason);
        } else {
            LOG.debug("Patch radar: thread page of {} {} failed again ({})", item.source(), item.threadId(), reason);
        }
        if (p.storedIncomplete) {
            // Keeps the stored copy; asked again after incompleteRetry if the feed still lists it.
            pending.remove(item.threadId());
            incompleteTried.put(item.threadId(), now);
            return;
        }
        if (p.attempts < properties.threadAttempts()) {
            p.nextAt = now.plus(properties.threadRetry().multipliedBy(p.attempts));
            return;
        }
        pending.remove(item.threadId());
        incompleteTried.put(item.threadId(), now);
        List<NoteLine> lines;
        try {
            lines = forum.contentLines(item.contentHtml());
        } catch (RuntimeException e) {
            lines = List.of();
        }
        save(item, now, false, lines);
        LOG.warn("Patch radar: {} note {} stored from the feed's cut-off copy ({} lines)", item.source(),
                item.threadId(), lines.size());
    }

    private PatchNote save(FeedItem item, Instant now, boolean complete, List<NoteLine> lines) {
        PatchNote note = new PatchNote(item.threadId(), item.source(), item.title(), item.url(), item.publishedAt(),
                now.truncatedTo(ChronoUnit.MILLIS), complete, match(matcher, lines));
        store.save(note);
        invalidate();
        return note;
    }

    // ---- matching

    private void refreshMatcher() {
        Optional<PriceFeed> catalog = priceFeeds.current(PriceFeedName.CATALOG);
        if (catalog.isEmpty() || catalog.get().etag().equals(matcherEtag)) {
            return;
        }
        matcherEtag = catalog.get().etag();
        ItemMatcher next;
        try {
            next = ItemMatcher.of(itemNames.names(catalog.get()));
        } catch (RuntimeException e) {
            LOG.warn("Patch radar: item names unreadable ({}); keeping the previous ones", e.getClass().getSimpleName());
            return;
        }
        matcher = next;
        int changed = 0;
        for (PatchNote note : store.all()) {
            List<NoteLine> lines = match(next, note.lines());
            if (!lines.equals(note.lines())) {
                store.save(note.withLines(lines));
                changed++;
            }
        }
        invalidate();
        if (changed > 0) {
            LOG.info("Patch radar: item names changed, {} notes matched again", changed);
        }
    }

    private static List<NoteLine> match(ItemMatcher matcher, List<NoteLine> lines) {
        List<NoteLine> matched = new ArrayList<>(lines.size());
        for (NoteLine line : lines) {
            matched.add(line.withItems(matcher.match(line.text())));
        }
        return matched;
    }

    private static int countItems(PatchNote note) {
        return (int) note.lines().stream().flatMap(line -> line.itemIds().stream()).distinct().count();
    }

    // ---- query

    @Override
    public RecentPatchNotes recent(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        Recent current = recent;
        if (current == null) {
            long loadedAt = generation.get();
            current = new Recent(store.recent(MAX_LIMIT), matcher);
            if (generation.get() == loadedAt) {
                recent = current;
            }
        }
        return current.answer(limit);
    }

    private void invalidate() {
        generation.incrementAndGet();
        recent = null;
    }

    /** The newest notes as loaded, with the answers built from them per limit. */
    private static final class Recent {

        private final List<PatchNote> notes;
        private final ItemMatcher matcher;
        private final Map<Integer, RecentPatchNotes> answers = new ConcurrentHashMap<>();

        Recent(List<PatchNote> notes, ItemMatcher matcher) {
            this.notes = notes;
            this.matcher = matcher;
        }

        RecentPatchNotes answer(int limit) {
            return answers.computeIfAbsent(limit, this::build);
        }

        private RecentPatchNotes build(int limit) {
            List<PatchNote> page = notes.subList(0, Math.min(limit, notes.size()));
            Map<String, String> names = new TreeMap<>();
            for (PatchNote note : page) {
                for (NoteLine line : note.lines()) {
                    for (String id : line.itemIds()) {
                        String name = matcher.name(id);
                        if (name != null) {
                            names.put(id, name);
                        }
                    }
                }
            }
            return new RecentPatchNotes(etag(page, names), page, names);
        }
    }

    /** A strong ETag over everything the answer carries: the first 128 bits of a SHA-256, quoted. */
    static String etag(List<PatchNote> notes, Map<String, String> names) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (PatchNote note : notes) {
                digest.update(note.toString().getBytes(StandardCharsets.UTF_8));
            }
            digest.update(names.toString().getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest.digest(), 0, 16) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }

    /** One feed's polling state. Only under the service's lock. */
    private static final class FeedState {
        String lastModified;
        Instant nextAt = Instant.MIN;
        int failures;
        boolean failing;
    }

    /** A thread waiting for its page. */
    private static final class Pending {
        final FeedItem item;
        final boolean storedIncomplete;
        int attempts;
        Instant nextAt = Instant.MIN;

        Pending(FeedItem item, boolean storedIncomplete) {
            this.item = item;
            this.storedIncomplete = storedIncomplete;
        }
    }
}
