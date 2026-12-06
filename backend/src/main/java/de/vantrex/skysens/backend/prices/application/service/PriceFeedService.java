package de.vantrex.skysens.backend.prices.application.service;

import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.application.port.out.HypixelItemsResource;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedEncoder;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedStore;
import de.vantrex.skysens.backend.prices.application.port.out.SkyHelperPrices;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.backend.prices.domain.PriceFeedRules;
import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Downloads SkyHelper's market prices and Hypixel's items resource on their intervals and serves the last good copy
 * of each. A download replaces the copy only when it passes {@link PriceFeedRules}; a failed or implausible download
 * keeps the previous copy and is retried after {@link PriceFeedProperties#retry()}. The copies are stored, so a
 * restart serves them at once and downloads only those older than their interval.
 *
 * <p>A download whose content equals the current copy keeps the body and its ETag (clients get 304) and only moves
 * {@link PriceFeed#fetchedAt()}.
 */
@Service
public class PriceFeedService implements PriceFeedQuery {

    private static final Logger LOG = LoggerFactory.getLogger(PriceFeedService.class);

    private final PriceFeedStore store;
    private final SkyHelperPrices marketSource;
    private final HypixelItemsResource itemsSource;
    private final PriceFeedEncoder encoder;
    private final PriceFeedProperties properties;
    private final Clock clock;
    private final Map<PriceFeedName, FeedState> states = new EnumMap<>(PriceFeedName.class);

    public PriceFeedService(PriceFeedStore store, SkyHelperPrices marketSource, HypixelItemsResource itemsSource,
            PriceFeedEncoder encoder, PriceFeedProperties properties, Clock clock) {
        this.store = store;
        this.marketSource = marketSource;
        this.itemsSource = itemsSource;
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
        for (PriceFeedName name : PriceFeedName.values()) {
            states.put(name, new FeedState());
        }
    }

    @Override
    public Optional<PriceFeed> current(PriceFeedName name) {
        FeedState state = states.get(name);
        loadStoredOnce(name, state);
        return Optional.ofNullable(state.current);
    }

    /** The scheduler: downloads each feed whose copy is older than its interval (or missing). */
    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT30S")
    public synchronized void refreshDue() {
        if (!properties.enabled()) {
            return;
        }
        for (PriceFeedName name : PriceFeedName.values()) {
            if (due(name)) {
                refresh(name);
            }
        }
    }

    /** Whether {@code name} should be downloaded now. */
    synchronized boolean due(PriceFeedName name) {
        FeedState state = states.get(name);
        loadStoredOnce(name, state);
        Instant now = clock.instant();
        if (now.isBefore(state.retryAt)) {
            return false;
        }
        PriceFeed current = state.current;
        return current == null || !now.isBefore(current.fetchedAt().plus(interval(name)));
    }

    /**
     * Downloads {@code name} now and serves it if it passes the rules.
     *
     * @return whether the download was kept
     */
    public synchronized boolean refresh(PriceFeedName name) {
        FeedState state = states.get(name);
        loadStoredOnce(name, state);
        // Millisecond precision: what the header carries, and what the database keeps exactly (it stores micros).
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        PriceFeed next;
        try {
            next = switch (name) {
                case MARKET -> downloadMarket(state.current, now);
                case CATALOG -> downloadCatalog(state.current, now);
            };
        } catch (PriceSourceException e) {
            failed(name, state, now, e.getMessage());
            return false;
        } catch (RuntimeException e) {
            failed(name, state, now, e.getClass().getSimpleName());
            return false;
        }
        state.current = next;
        state.retryAt = Instant.MIN;
        if (state.failing) {
            state.failing = false;
            LOG.info("Price feed {}: downloads work again", name.key());
        }
        try {
            store.save(next);
        } catch (RuntimeException e) {
            // Served from memory anyway; the next download stores it again.
            LOG.warn("Price feed {}: storing the new copy failed ({})", name.key(), e.getClass().getSimpleName());
        }
        return true;
    }

    private PriceFeed downloadMarket(PriceFeed current, Instant now) {
        Map<String, Double> prices = marketSource.download();
        Optional<String> problem = PriceFeedRules.marketProblem(prices, properties.minMarketEntries());
        if (problem.isPresent()) {
            throw new PriceSourceException("market prices unusable: " + problem.get());
        }
        byte[] body = encoder.market(prices);
        String etag = etag(body);
        if (current != null && current.etag().equals(etag)) {
            return current.confirmedAt(now);
        }
        return new PriceFeed(PriceFeedName.MARKET, now, etag, gzip(body));
    }

    private PriceFeed downloadCatalog(PriceFeed current, Instant now) {
        Map<String, NetworthCatalogItem> items = itemsSource.download();
        Optional<String> problem = PriceFeedRules.catalogProblem(items.size(), properties.minCatalogItems());
        if (problem.isPresent()) {
            throw new PriceSourceException("items resource unusable: " + problem.get());
        }
        // The body carries its first download time, so the ETag is the hash of the items alone.
        String etag = etag(encoder.catalogItems(items));
        if (current != null && current.etag().equals(etag)) {
            return current.confirmedAt(now);
        }
        byte[] body = encoder.catalog(new NetworthCatalogResponse(now.toEpochMilli(), items));
        return new PriceFeed(PriceFeedName.CATALOG, now, etag, gzip(body));
    }

    private void failed(PriceFeedName name, FeedState state, Instant now, String reason) {
        state.retryAt = now.plus(properties.retry());
        PriceFeed current = state.current;
        String keeping = current == null ? "no copy to serve yet" : "keeping the copy from " + current.fetchedAt();
        if (!state.failing) {
            state.failing = true;
            LOG.warn("Price feed {}: download failed ({}); {}", name.key(), reason, keeping);
        } else {
            LOG.debug("Price feed {}: download failed again ({}); {}", name.key(), reason, keeping);
        }
    }

    private Duration interval(PriceFeedName name) {
        return switch (name) {
            case MARKET -> properties.marketInterval();
            case CATALOG -> properties.catalogInterval();
        };
    }

    private void loadStoredOnce(PriceFeedName name, FeedState state) {
        if (state.loaded) {
            return;
        }
        synchronized (state) {
            if (state.loaded) {
                return;
            }
            try {
                Optional<PriceFeed> stored = store.load(name);
                if (stored.isPresent() && state.current == null) {
                    state.current = stored.get();
                }
            } catch (RuntimeException e) {
                LOG.warn("Price feed {}: stored copy not readable ({})", name.key(), e.getClass().getSimpleName());
            }
            state.loaded = true;
        }
    }

    /** A strong ETag: the first 128 bits of the SHA-256 of the content, quoted. */
    static String etag(byte[] content) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            return "\"" + HexFormat.of().formatHex(hash, 0, 16) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }

    static byte[] gzip(byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, content.length / 4));
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** One feed's state. {@code current} is read by request threads; the rest only under the service's lock. */
    private static final class FeedState {
        volatile PriceFeed current;
        volatile boolean loaded;
        Instant retryAt = Instant.MIN;
        boolean failing;
    }
}
