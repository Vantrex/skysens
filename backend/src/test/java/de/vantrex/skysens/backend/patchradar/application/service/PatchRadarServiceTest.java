package de.vantrex.skysens.backend.patchradar.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery.RecentPatchNotes;
import de.vantrex.skysens.backend.patchradar.application.port.out.ForumSource;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.patchradar.application.port.out.ItemNamesSource;
import de.vantrex.skysens.backend.patchradar.application.port.out.MarketSource;
import de.vantrex.skysens.backend.patchradar.application.port.out.PatchNoteStore;
import de.vantrex.skysens.backend.patchradar.domain.BazaarMarket;
import de.vantrex.skysens.backend.patchradar.domain.Direction;
import de.vantrex.skysens.backend.patchradar.domain.FeedItem;
import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import de.vantrex.skysens.backend.patchradar.domain.Suggestion;
import de.vantrex.skysens.backend.push.application.port.in.BroadcastUseCase;
import de.vantrex.skysens.shared.bi.api.PatchNotePush;
import de.vantrex.skysens.shared.bi.api.PatchSuggestionDto;
import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The poller's rules with an in-memory forum, store and catalog: no network, no database. */
class PatchRadarServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-08T12:00:00Z");
    private static final String ADDRESS = "192.0.2.1";

    private final MovableClock clock = new MovableClock(T0);
    private final FakeForum forum = new FakeForum();
    private final MemoryStore store = new MemoryStore();
    private final FakeCatalog catalog = new FakeCatalog();
    private final PatchRadarProperties properties = new PatchRadarProperties(true, "https://alpha.example/rss",
            "https://live.example/rss", "test-agent", Duration.ofMinutes(3), Duration.ofMinutes(30),
            Duration.ofSeconds(10), Duration.ofMinutes(1), 3, Duration.ofHours(1), Duration.ofSeconds(1),
            Duration.ofSeconds(1), 1 << 20, Duration.ofMinutes(5), 1000, 5);
    private final FakeMarket market = new FakeMarket();
    private final List<Object> pushed = new ArrayList<>();
    private final PatchRadarService service = new PatchRadarService(forum, store, catalog, catalog, market,
            new BroadcastUseCase() {
                @Override
                public void broadcast(Object message) {
                    pushed.add(message);
                }

                @Override
                public int connections() {
                    return 0;
                }
            }, properties, clock);

    private static FeedItem item(long id, PatchSource source, String author, Instant published) {
        return new FeedItem(id, source, "Note " + id, "https://hypixel.net/threads/note." + id + "/", published,
                author, "<div class=\"bbWrapper\"><ul><li>Cut off Copper Ingot line</li></ul></div>");
    }

    private static FeedItem official(long id, Instant published) {
        return item(id, PatchSource.ALPHA, "Hypixel Team", published);
    }

    @Test
    void storesNewHypixelTeamThreadsWithMatchedItemsAndIgnoresPlayers() {
        catalog.names(Map.of("COPPER_INGOT", "Copper Ingot", "BLADE_OIL", "Blade Oil"));
        forum.feeds.put(PatchSource.ALPHA, List.of(official(1, T0), item(2, PatchSource.ALPHA, "ExamplePlayer", T0)));
        forum.thread("https://hypixel.net/threads/note.1/",
                List.of(NoteLine.of("Changes", 0, "Copper Ingot now sells for more"),
                        NoteLine.of("Changes", 0, "Nothing here")));

        service.poll();

        assertThat(store.notes).containsOnlyKeys(1L);
        PatchNote note = store.notes.get(1L);
        assertThat(note.complete()).isTrue();
        assertThat(note.lines().getFirst().itemIds()).containsExactly("COPPER_INGOT");
        assertThat(note.lines().get(1).itemIds()).isEmpty();
        assertThat(forum.threadRequests).containsExactly("https://hypixel.net/threads/note.1/");

        RecentPatchNotes recent = service.recent(20, ADDRESS);
        assertThat(recent.notes()).extracting(PatchNote::threadId).containsExactly(1L);
        assertThat(recent.itemNames()).containsExactly(Map.entry("COPPER_INGOT", "Copper Ingot"));
    }

    @Test
    void asksTheFeedsConditionallyOncePerInterval() {
        forum.lastModified = "Tue, 08 Dec 2026 12:00:00 GMT";
        forum.feeds.put(PatchSource.ALPHA, List.of());
        forum.feeds.put(PatchSource.LIVE, List.of());

        service.poll();
        service.poll();
        assertThat(forum.feedRequests).containsExactly("ALPHA:null", "LIVE:null");

        clock.advance(Duration.ofMinutes(3));
        forum.notModified = true;
        service.poll();
        assertThat(forum.feedRequests).containsExactly("ALPHA:null", "LIVE:null",
                "ALPHA:Tue, 08 Dec 2026 12:00:00 GMT", "LIVE:Tue, 08 Dec 2026 12:00:00 GMT");
    }

    @Test
    void readsOneThreadPagePerGapNewestFirst() {
        forum.feeds.put(PatchSource.LIVE, List.of(official(10, T0.minusSeconds(60)), official(11, T0)));
        forum.thread("https://hypixel.net/threads/note.10/", List.of(NoteLine.of(null, 0, "a")));
        forum.thread("https://hypixel.net/threads/note.11/", List.of(NoteLine.of(null, 0, "b")));

        service.poll();
        service.poll();
        assertThat(forum.threadRequests).containsExactly("https://hypixel.net/threads/note.11/");

        clock.advance(Duration.ofSeconds(10));
        service.poll();
        assertThat(forum.threadRequests).containsExactly("https://hypixel.net/threads/note.11/",
                "https://hypixel.net/threads/note.10/");
        assertThat(store.notes).containsOnlyKeys(10L, 11L);

        // Known threads are not read again when the feed changes.
        clock.advance(Duration.ofMinutes(3));
        service.poll();
        assertThat(forum.threadRequests).hasSize(2);
    }

    @Test
    void aFailingFeedBacksOffUpToTheMaximum() {
        forum.feedFailure = true;

        service.poll();
        assertThat(forum.feedRequests).hasSize(2);

        clock.advance(Duration.ofMinutes(5));
        service.poll();
        assertThat(forum.feedRequests).as("first wait is 6 minutes").hasSize(2);
        clock.advance(Duration.ofMinutes(1));
        service.poll();
        assertThat(forum.feedRequests).hasSize(4);

        for (int i = 0; i < 6; i++) {
            clock.advance(Duration.ofMinutes(30));
            service.poll();
        }
        assertThat(forum.feedRequests).as("never more than 30 minutes apart").hasSize(16);

        forum.feedFailure = false;
        forum.feeds.put(PatchSource.ALPHA, List.of());
        forum.feeds.put(PatchSource.LIVE, List.of());
        clock.advance(Duration.ofMinutes(30));
        service.poll();
        clock.advance(Duration.ofMinutes(3));
        service.poll();
        assertThat(forum.feedRequests).as("back to the interval").hasSize(20);
    }

    @Test
    void aThreadPageThatKeepsFailingIsStoredFromTheFeedCopyAndAskedAgainHourly() {
        catalog.names(Map.of("COPPER_INGOT", "Copper Ingot"));
        forum.feeds.put(PatchSource.ALPHA, List.of(official(5, T0)));

        service.poll();
        clock.advance(Duration.ofMinutes(1));
        service.poll();
        clock.advance(Duration.ofMinutes(2));
        service.poll();
        assertThat(forum.threadRequests).hasSize(3);

        PatchNote note = store.notes.get(5L);
        assertThat(note.complete()).isFalse();
        assertThat(note.lines()).containsExactly(
                new NoteLine(null, 0, "Cut off Copper Ingot line", List.of("COPPER_INGOT")));

        // While the feed lists it, the page is asked again after an hour, and replaces the copy once it works.
        forum.thread("https://hypixel.net/threads/note.5/", List.of(NoteLine.of(null, 0, "Full line")));
        clock.advance(Duration.ofMinutes(30));
        service.poll();
        assertThat(forum.threadRequests).hasSize(3);
        clock.advance(Duration.ofMinutes(30));
        service.poll();
        service.poll();
        assertThat(forum.threadRequests).hasSize(4);
        assertThat(store.notes.get(5L).complete()).isTrue();
        assertThat(store.notes.get(5L).lines()).extracting(NoteLine::text).containsExactly("Full line");
    }

    @Test
    void matchesEveryNoteAgainWhenTheCatalogChanges() {
        forum.feeds.put(PatchSource.ALPHA, List.of(official(7, T0)));
        forum.thread("https://hypixel.net/threads/note.7/", List.of(NoteLine.of(null, 0, "Added the Golemheart Lantern")));
        service.poll();
        assertThat(store.notes.get(7L).lines().getFirst().itemIds()).isEmpty();
        String before = service.recent(20, ADDRESS).etag();

        // The item is released: Hypixel's items resource now names it.
        catalog.names(Map.of("GOLEMHEART_LANTERN", "Golemheart Lantern"));
        service.poll();

        assertThat(store.notes.get(7L).lines().getFirst().itemIds()).containsExactly("GOLEMHEART_LANTERN");
        RecentPatchNotes after = service.recent(20, ADDRESS);
        assertThat(after.etag()).isNotEqualTo(before);
        assertThat(after.itemNames()).containsEntry("GOLEMHEART_LANTERN", "Golemheart Lantern");
        assertThat(service.recent(20, ADDRESS).etag()).isEqualTo(after.etag());
    }

    @Test
    void recentIsNewestFirstAndLimited() {
        for (int i = 1; i <= 3; i++) {
            store.save(new PatchNote(i, PatchSource.LIVE, "n" + i, "https://hypixel.net/threads/n." + i + "/",
                    T0.plusSeconds(i), T0, true, List.of()));
        }

        assertThat(service.recent(2, ADDRESS).notes()).extracting(PatchNote::threadId).containsExactly(3L, 2L);
        assertThat(service.recent(2, ADDRESS).etag()).isNotEqualTo(service.recent(3, ADDRESS).etag());
    }

    @Test
    void pushesANewNoteOnceWithItsSuggestions() {
        catalog.names(Map.of("ENCHANTED_COPPER", "Enchanted Copper", "POCKET_ROD", "Pocket Rod"));
        market.products.put("ENCHANTED_COPPER", new BazaarMarket.Product(110, 100, 1_000, 1_000));
        forum.feeds.put(PatchSource.LIVE, List.of(item(3, PatchSource.LIVE, "Hypixel Team", T0)));
        forum.thread("https://hypixel.net/threads/note.3/", List.of(NoteLine.of(null, 0,
                "Reworked the recipe of the Pocket Rod so that it no longer asks for Enchanted Copper")));

        service.poll();

        assertThat(pushed).hasSize(1);
        PatchNotePush push = (PatchNotePush) pushed.getFirst();
        assertThat(push.type()).isEqualTo(PatchNotePush.TYPE);
        assertThat(push.note().id()).isEqualTo(3L);
        assertThat(push.itemNames()).containsEntry("ENCHANTED_COPPER", "Enchanted Copper");
        PatchSuggestionDto idea = push.note().suggestions().getFirst();
        assertThat(idea.item()).isEqualTo("ENCHANTED_COPPER");
        assertThat(idea.direction()).isEqualTo("DOWN");
        assertThat(idea.action()).isEqualTo("SELL_OFFER");
        // POCKET_ROD is not on the bazaar: no suggestion
        assertThat(push.note().suggestions()).hasSize(1);

        clock.advance(Duration.ofMinutes(3));
        service.poll();
        assertThat(pushed).as("pushed once").hasSize(1);
    }

    @Test
    void oldNotesAreStoredButNotPushed() {
        forum.feeds.put(PatchSource.LIVE,
                List.of(item(4, PatchSource.LIVE, "Hypixel Team", T0.minus(Duration.ofDays(3)))));
        forum.thread("https://hypixel.net/threads/note.4/", List.of(NoteLine.of(null, 0, "Fixed a bug")));

        service.poll();

        assertThat(store.recent(10)).extracting(PatchNote::threadId).containsExactly(4L);
        assertThat(pushed).isEmpty();
    }

    @Test
    void readsCarrySuggestionsWithTheBazaarTheShortPollerLoaded() {
        catalog.names(Map.of("GLOSSY_GEMSTONE", "Glossy Gemstone"));
        market.products.put("GLOSSY_GEMSTONE", new BazaarMarket.Product(1000, 990, 100_000, 100_000));
        store.save(new PatchNote(9, PatchSource.LIVE, "n", "https://hypixel.net/threads/n.9/", T0, T0, true,
                List.of(new NoteLine(null, 0, "Increased Glossy Gemstone drop rates", List.of("GLOSSY_GEMSTONE")))));

        assertThat(service.recent(20, ADDRESS).suggestions().get(9L)).as("no bazaar loaded yet").isEmpty();
        assertThat(market.loads).isZero();
        service.poll();
        assertThat(market.loads).isEqualTo(1);

        List<Suggestion> ideas = service.recent(20, ADDRESS).suggestions().get(9L);
        assertThat(ideas).singleElement().satisfies(idea -> {
            assertThat(idea.direction()).isEqualTo(Direction.DOWN);
            assertThat(idea.action()).isEqualTo(Suggestion.Action.INSTA_SELL);
            assertThat(idea.price()).isEqualTo(990);
        });
        service.poll();
        assertThat(market.loads).as("reused for the TTL").isEqualTo(1);
        clock.advance(Duration.ofMinutes(15));
        service.poll();
        assertThat(market.loads).as("not loaded while nobody reads").isEqualTo(1);
    }

    @Test
    void readsAreRateLimitedPerAddress() {
        for (int i = 0; i < 5; i++) {
            service.recent(20, ADDRESS);
        }
        assertThatThrownBy(() -> service.recent(20, ADDRESS)).isInstanceOf(ApiException.class);
        service.recent(20, "198.51.100.7");
    }

    // ---- fakes

    static final class FakeMarket implements MarketSource {
        final Map<String, BazaarMarket.Product> products = new HashMap<>();
        int loads;

        @Override
        public BazaarMarket load() {
            loads++;
            return new BazaarMarket(products);
        }
    }

    static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    static final class FakeForum implements ForumSource {
        final Map<PatchSource, List<FeedItem>> feeds = new EnumMap<>(PatchSource.class);
        final Map<String, List<NoteLine>> threads = new HashMap<>();
        final List<String> feedRequests = new ArrayList<>();
        final List<String> threadRequests = new ArrayList<>();
        boolean feedFailure;
        boolean notModified;
        String lastModified;

        void thread(String url, List<NoteLine> lines) {
            threads.put(url, lines);
        }

        @Override
        public FeedResult feed(PatchSource source, String ifModifiedSince) {
            feedRequests.add(source + ":" + ifModifiedSince);
            if (feedFailure) {
                throw new ForumException("down");
            }
            if (notModified) {
                return FeedResult.unchanged(lastModified);
            }
            return new FeedResult(false, lastModified, feeds.getOrDefault(source, List.of()));
        }

        @Override
        public List<NoteLine> threadLines(String url) {
            threadRequests.add(url);
            List<NoteLine> lines = threads.get(url);
            if (lines == null) {
                throw new ForumException("challenge page");
            }
            return lines;
        }

        @Override
        public List<NoteLine> contentLines(String html) {
            return List.of(NoteLine.of(null, 0, html.replaceAll("<[^>]+>", "")));
        }
    }

    static final class MemoryStore implements PatchNoteStore {
        final Map<Long, PatchNote> notes = new LinkedHashMap<>();

        @Override
        public Map<Long, Boolean> stored(Collection<Long> threadIds) {
            Map<Long, Boolean> stored = new HashMap<>();
            for (Long id : threadIds) {
                if (notes.containsKey(id)) {
                    stored.put(id, notes.get(id).complete());
                }
            }
            return stored;
        }

        @Override
        public void save(PatchNote note) {
            notes.put(note.threadId(), note);
        }

        @Override
        public List<PatchNote> recent(int limit) {
            return notes.values().stream()
                    .sorted(Comparator.comparing(PatchNote::publishedAt).reversed())
                    .limit(limit).toList();
        }

        @Override
        public List<PatchNote> all() {
            return List.copyOf(notes.values());
        }
    }

    static final class FakeCatalog implements PriceFeedQuery, ItemNamesSource {
        private Map<String, String> names;
        private int version;

        void names(Map<String, String> names) {
            this.names = names;
            version++;
        }

        @Override
        public Optional<PriceFeed> current(PriceFeedName name) {
            if (names == null || name != PriceFeedName.CATALOG) {
                return Optional.empty();
            }
            return Optional.of(new PriceFeed(PriceFeedName.CATALOG, T0, "\"v" + version + "\"", new byte[0]));
        }

        @Override
        public Map<String, String> names(PriceFeed catalog) {
            return names;
        }
    }
}
