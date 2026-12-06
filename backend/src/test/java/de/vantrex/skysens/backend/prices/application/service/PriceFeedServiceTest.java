package de.vantrex.skysens.backend.prices.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.prices.application.port.out.HypixelItemsResource;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedEncoder;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedStore;
import de.vantrex.skysens.backend.prices.application.port.out.SkyHelperPrices;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** The refresh rules of the price feed with fake sources and store (no Spring, no database, no HTTP). */
class PriceFeedServiceTest {

    private static final Instant START = Instant.parse("2026-12-06T12:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final FakeStore store = new FakeStore();
    private Supplier<Map<String, Double>> market = () -> prices(3, 1.0);
    private Supplier<Map<String, NetworthCatalogItem>> items = () -> items(2);

    private PriceFeedService service(boolean enabled) {
        PriceFeedProperties properties = new PriceFeedProperties(enabled, "http://market.invalid",
                "http://items.invalid", Duration.ofMinutes(5), Duration.ofHours(1), Duration.ofMinutes(1),
                Duration.ofSeconds(5), Duration.ofSeconds(30), 1 << 20, 3, 2);
        SkyHelperPrices marketSource = () -> market.get();
        HypixelItemsResource itemsSource = () -> items.get();
        return new PriceFeedService(store, marketSource, itemsSource, new FakeEncoder(), properties, clock);
    }

    private static Map<String, Double> prices(int count, double price) {
        Map<String, Double> prices = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            prices.put("ITEM_" + i, price + i);
        }
        return prices;
    }

    private static Map<String, NetworthCatalogItem> items(int count) {
        Map<String, NetworthCatalogItem> items = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            items.put("ITEM_" + i, new NetworthCatalogItem("SWORD", 1.0 + i, null, null, "Item " + i, "RARE", null,
                    null, null));
        }
        return items;
    }

    private static String body(PriceFeed feed) {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(feed.gzip()))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void firstDownloadIsServedAndStored() {
        PriceFeedService service = service(true);
        assertThat(service.current(PriceFeedName.MARKET)).isEmpty();

        assertThat(service.refresh(PriceFeedName.MARKET)).isTrue();

        PriceFeed feed = service.current(PriceFeedName.MARKET).orElseThrow();
        assertThat(feed.fetchedAt()).isEqualTo(START);
        assertThat(feed.etag()).matches("\"[0-9a-f]{32}\"");
        assertThat(body(feed)).isEqualTo("{ITEM_0=1.0, ITEM_1=2.0, ITEM_2=3.0}");
        assertThat(store.rows.get(PriceFeedName.MARKET)).isSameAs(feed);
    }

    @Test
    void aFailedDownloadKeepsTheGoodCopyAndWaitsBeforeTheRetry() {
        PriceFeedService service = service(true);
        service.refresh(PriceFeedName.MARKET);
        PriceFeed good = service.current(PriceFeedName.MARKET).orElseThrow();

        clock.advance(Duration.ofMinutes(5));
        market = () -> {
            throw new PriceSourceException("SkyHelper prices answered HTTP 500");
        };
        assertThat(service.due(PriceFeedName.MARKET)).isTrue();
        assertThat(service.refresh(PriceFeedName.MARKET)).isFalse();

        assertThat(service.current(PriceFeedName.MARKET)).containsSame(good);
        assertThat(store.rows.get(PriceFeedName.MARKET)).isSameAs(good);
        assertThat(service.due(PriceFeedName.MARKET)).isFalse();
        clock.advance(Duration.ofSeconds(59));
        assertThat(service.due(PriceFeedName.MARKET)).isFalse();
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.due(PriceFeedName.MARKET)).isTrue();
    }

    @Test
    void anImplausibleDownloadNeverReplacesTheGoodCopy() {
        PriceFeedService service = service(true);
        service.refresh(PriceFeedName.MARKET);
        service.refresh(PriceFeedName.CATALOG);
        PriceFeed goodMarket = service.current(PriceFeedName.MARKET).orElseThrow();
        PriceFeed goodCatalog = service.current(PriceFeedName.CATALOG).orElseThrow();

        market = () -> prices(2, 1.0); // fewer than the minimum of 3
        assertThat(service.refresh(PriceFeedName.MARKET)).isFalse();
        market = () -> prices(3, -5.0); // a negative price
        assertThat(service.refresh(PriceFeedName.MARKET)).isFalse();
        market = () -> {
            Map<String, Double> prices = prices(3, 1.0);
            prices.put("NAN", Double.NaN);
            return prices;
        };
        assertThat(service.refresh(PriceFeedName.MARKET)).isFalse();
        items = () -> items(1);
        assertThat(service.refresh(PriceFeedName.CATALOG)).isFalse();
        items = () -> {
            throw new IllegalStateException("bug in a parser");
        };
        assertThat(service.refresh(PriceFeedName.CATALOG)).isFalse();

        assertThat(service.current(PriceFeedName.MARKET)).containsSame(goodMarket);
        assertThat(service.current(PriceFeedName.CATALOG)).containsSame(goodCatalog);
        assertThat(store.saves).isEqualTo(2);
    }

    @Test
    void unchangedContentKeepsBodyAndEtagAndMovesFetchedAt() {
        PriceFeedService service = service(true);
        service.refresh(PriceFeedName.MARKET);
        service.refresh(PriceFeedName.CATALOG);
        PriceFeed market1 = service.current(PriceFeedName.MARKET).orElseThrow();
        PriceFeed catalog1 = service.current(PriceFeedName.CATALOG).orElseThrow();

        clock.advance(Duration.ofHours(1));
        service.refresh(PriceFeedName.MARKET);
        service.refresh(PriceFeedName.CATALOG);

        PriceFeed market2 = service.current(PriceFeedName.MARKET).orElseThrow();
        PriceFeed catalog2 = service.current(PriceFeedName.CATALOG).orElseThrow();
        assertThat(market2.etag()).isEqualTo(market1.etag());
        assertThat(market2.gzip()).isSameAs(market1.gzip());
        assertThat(market2.fetchedAt()).isEqualTo(START.plus(Duration.ofHours(1)));
        assertThat(catalog2.etag()).isEqualTo(catalog1.etag());
        assertThat(catalog2.gzip()).isSameAs(catalog1.gzip());
        // the catalog body keeps the time its content was first downloaded
        assertThat(body(catalog2)).contains("fetchedAt=" + START.toEpochMilli());
        assertThat(catalog2.fetchedAt()).isEqualTo(START.plus(Duration.ofHours(1)));

        market = () -> prices(3, 2.0);
        service.refresh(PriceFeedName.MARKET);
        assertThat(service.current(PriceFeedName.MARKET).orElseThrow().etag()).isNotEqualTo(market1.etag());
    }

    @Test
    void aRestartServesTheStoredCopyAndDownloadsOnlyWhenItIsOld() {
        PriceFeedService before = service(true);
        before.refresh(PriceFeedName.MARKET);
        before.refresh(PriceFeedName.CATALOG);
        PriceFeed stored = store.rows.get(PriceFeedName.MARKET);

        clock.advance(Duration.ofMinutes(3));
        market = () -> {
            throw new AssertionError("must not download a young copy");
        };
        PriceFeedService after = service(true);
        assertThat(after.current(PriceFeedName.MARKET)).containsSame(stored);
        after.refreshDue();
        assertThat(after.current(PriceFeedName.MARKET)).containsSame(stored);

        clock.advance(Duration.ofMinutes(2));
        market = () -> prices(4, 1.0);
        assertThat(after.due(PriceFeedName.MARKET)).isTrue();
        assertThat(after.due(PriceFeedName.CATALOG)).isFalse();
        after.refreshDue();
        assertThat(after.current(PriceFeedName.MARKET).orElseThrow().fetchedAt())
                .isEqualTo(START.plus(Duration.ofMinutes(5)));
        assertThat(after.current(PriceFeedName.CATALOG).orElseThrow().fetchedAt()).isEqualTo(START);
    }

    @Test
    void disabledDownloadsNothingButServesTheStoredCopy() {
        service(true).refresh(PriceFeedName.MARKET);
        market = () -> {
            throw new AssertionError("disabled");
        };
        items = () -> {
            throw new AssertionError("disabled");
        };
        clock.advance(Duration.ofDays(1));
        PriceFeedService disabled = service(false);

        disabled.refreshDue();

        assertThat(disabled.current(PriceFeedName.MARKET)).isPresent();
        assertThat(disabled.current(PriceFeedName.CATALOG)).isEmpty();
    }

    @Test
    void aStoreFailureStillServesTheNewCopy() {
        store.failSaves = true;
        PriceFeedService service = service(true);

        assertThat(service.refresh(PriceFeedName.MARKET)).isTrue();

        assertThat(service.current(PriceFeedName.MARKET)).isPresent();
    }

    private static final class FakeStore implements PriceFeedStore {
        final Map<PriceFeedName, PriceFeed> rows = new EnumMap<>(PriceFeedName.class);
        int saves;
        boolean failSaves;

        @Override
        public Optional<PriceFeed> load(PriceFeedName name) {
            return Optional.ofNullable(rows.get(name));
        }

        @Override
        public void save(PriceFeed feed) {
            if (failSaves) {
                throw new IllegalStateException("database down");
            }
            saves++;
            rows.put(feed.name(), feed);
        }
    }

    /** Readable stand-in for the JSON encoder (an adapter). */
    private static final class FakeEncoder implements PriceFeedEncoder {
        @Override
        public byte[] market(Map<String, Double> prices) {
            return new TreeMap<>(prices).toString().getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public byte[] catalogItems(Map<String, NetworthCatalogItem> items) {
            return new TreeMap<>(items).toString().getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public byte[] catalog(NetworthCatalogResponse response) {
            return ("fetchedAt=" + response.fetchedAt() + " " + new TreeMap<>(response.items()))
                    .getBytes(StandardCharsets.UTF_8);
        }
    }
}
