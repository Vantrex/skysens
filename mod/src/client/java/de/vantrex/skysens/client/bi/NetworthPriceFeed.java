package de.vantrex.skysens.client.bi;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.skyblock.price.BazaarOrderBook;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.networth.catalog.CatalogItems;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.price.BazaarPrices;
import de.vantrex.skysens.shared.networth.price.NetworthPriceBook;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The prices of a networth reading (design T074 2.4, docs/architecture/networth.md#prices-mod): SkyHelper's market
 * prices and Hypixel's item catalog from our backend ({@code /prices/market}, {@code /prices/catalog}, with
 * {@code If-None-Match}), Hypixel's public bazaar order book, and our lowest BIN as the fallback.
 * <ul>
 *     <li>The two backend feeds are kept on disk ({@code config/skysens/networth/prices.json.gz} and
 *     {@code catalog.json.gz}, persisted names) and loaded from there first, so readings work while the backend is
 *     unreachable.</li>
 *     <li>Refreshed at most every 5 minutes (market, bazaar) and every hour (catalog), a minute after a failure; only
 *     while the recorder runs ({@link #refresh(long)} is called by it).</li>
 * </ul>
 * {@link #refresh(long)} runs on {@code SkysensBackend}'s worker thread (network), {@link #books(long)} on the
 * recorder's thread; they share only immutable values behind volatile fields.
 */
final class NetworthPriceFeed {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final Gson GSON = new Gson();
    static final long MARKET_INTERVAL_MS = 5 * 60_000L;
    static final long CATALOG_INTERVAL_MS = 60 * 60_000L;
    static final long BAZAAR_INTERVAL_MS = 5 * 60_000L;
    static final long RETRY_MS = 60_000L;
    /** How long readings wait for the catalog before they run without it (rules that need it are then skipped). */
    static final long CATALOG_WAIT_MS = 10 * 60_000L;
    private static final String MARKET_FILE = "prices.json.gz";
    private static final String CATALOG_FILE = "catalog.json.gz";

    private static final Pattern PET = Pattern.compile("LVL_\\d+_([A-Z]+)_(.+)");
    private static final Pattern RUNE = Pattern.compile("RUNE_(.+)_(\\d+)");
    private static final Pattern ENCHANTMENT = Pattern.compile("ENCHANTMENT_(.+)_(\\d+)");

    private final Path dir;
    // written by refresh (backend worker), read by books (networth thread): immutable values behind volatile fields
    private volatile @Nullable Map<String, Double> market;
    private volatile @Nullable ItemCatalog catalog;
    private volatile @Nullable BazaarOrderBook bazaar;
    private volatile long firstRefreshAt;
    // backend worker only
    private @Nullable String marketEtag;
    private @Nullable String catalogEtag;
    private long nextMarketAt;
    private long nextCatalogAt;
    private long nextBazaarAt;
    private boolean diskLoaded;
    private @Nullable String lastProblem;

    /** The price books of one reading. */
    record Books(@NotNull PriceBook buyOrder, @NotNull PriceBook instaBuy, @NotNull ItemCatalog catalog) {
    }

    NetworthPriceFeed(@NotNull Path dir) {
        this.dir = dir;
    }

    /** Fetches what is due. Blocking (network); never throws. */
    void refresh(long now) {
        if (firstRefreshAt == 0) {
            firstRefreshAt = now;
        }
        if (!diskLoaded) {
            diskLoaded = true;
            loadDisk();
        }
        ItemPriceService.getInstance().prefetchOwn(); // the lowest BIN fallback
        if (now >= nextBazaarAt) {
            try {
                bazaar = BazaarOrderBook.fetch();
                nextBazaarAt = now + BAZAAR_INTERVAL_MS;
            } catch (Exception e) {
                nextBazaarAt = now + RETRY_MS;
                problem("bazaar: " + e);
            }
        }
        if (now < nextMarketAt && now < nextCatalogAt) {
            return;
        }
        final String origin;
        final String token;
        try {
            origin = SkysensBackend.getInstance().origin();
            token = SkysensBackend.getInstance().auth().session(origin).token();
        } catch (IOException | BackendAuth.LoginException | IllegalArgumentException e) {
            nextMarketAt = Math.max(nextMarketAt, now + RETRY_MS);
            nextCatalogAt = Math.max(nextCatalogAt, now + RETRY_MS);
            problem("not logged in to the backend: " + e.getMessage());
            return;
        }
        final BackendClient client = SkysensBackend.getInstance().client();
        if (now >= nextMarketAt) {
            try {
                final BackendClient.FeedResponse response = client.getFeed(origin, ApiPaths.PRICES_MARKET, token, marketEtag);
                if (response.body() != null) {
                    market = Map.copyOf(parseMarket(new ByteArrayInputStream(response.body())));
                    save(MARKET_FILE, response.body());
                }
                marketEtag = response.etag();
                nextMarketAt = now + MARKET_INTERVAL_MS;
                lastProblem = null;
            } catch (IOException | RuntimeException e) {
                nextMarketAt = now + retryMs(e);
                problem("market prices: " + shortText(e));
            }
        }
        if (now >= nextCatalogAt) {
            try {
                final BackendClient.FeedResponse response = client.getFeed(origin, ApiPaths.PRICES_CATALOG, token, catalogEtag);
                if (response.body() != null) {
                    catalog = parseCatalog(new ByteArrayInputStream(response.body()));
                    save(CATALOG_FILE, response.body());
                }
                catalogEtag = response.etag();
                nextCatalogAt = now + CATALOG_INTERVAL_MS;
            } catch (IOException | RuntimeException e) {
                nextCatalogAt = now + retryMs(e);
                problem("item catalog: " + shortText(e));
            }
        }
    }

    /**
     * The books for a reading, or empty while prices are missing: the bazaar, and SkyHelper's prices or the lowest
     * BIN, and the catalog (or {@link #CATALOG_WAIT_MS} passed without one).
     */
    Optional<Books> books(long now) {
        final BazaarOrderBook book = bazaar;
        final Map<String, Double> prices = market;
        final boolean lowestBins = ItemPriceService.getInstance().hasLowestBins();
        if (book == null || prices == null && !lowestBins) {
            return Optional.empty();
        }
        if (catalog == null && (firstRefreshAt == 0 || now - firstRefreshAt < CATALOG_WAIT_MS)) {
            return Optional.empty();
        }
        final BazaarPrices bazaarPrices = new BazaarPrices() {
            @Override
            public OptionalDouble buyOrder(String id) {
                final BazaarOrderBook.Prices p = book.findById(id);
                return p == null ? OptionalDouble.empty() : OptionalDouble.of(p.highestBuyOrder());
            }

            @Override
            public OptionalDouble instaBuy(String id) {
                final BazaarOrderBook.Prices p = book.findById(id);
                return p == null ? OptionalDouble.empty() : OptionalDouble.of(p.lowestSellOffer());
            }
        };
        final PriceBook marketBook = prices == null ? PriceBook.EMPTY : PriceBook.of(prices);
        final PriceBook lowestBin = id -> ItemPriceService.getInstance().getLowestBin(neuId(id));
        return Optional.of(new Books(
                NetworthPriceBook.builder().bazaar(bazaarPrices, NetworthPriceMode.BO).market(marketBook)
                        .lowestBin(lowestBin).build(),
                NetworthPriceBook.builder().bazaar(bazaarPrices, NetworthPriceMode.IB).market(marketBook)
                        .lowestBin(lowestBin).build(),
                catalog == null ? ItemCatalog.EMPTY : catalog));
    }

    /**
     * The lowest BIN (NEU) id of a SkyHelper price id: pets {@code LVL_100_LEGENDARY_ENDER_DRAGON} ->
     * {@code ENDER_DRAGON;4} (one price per rarity), runes {@code RUNE_MUSIC_3} -> {@code MUSIC_RUNE;3}, books
     * {@code ENCHANTMENT_SHARPNESS_6} -> {@code SHARPNESS;6}; anything else as is.
     */
    static @NotNull String neuId(@NotNull String id) {
        Matcher m = PET.matcher(id);
        if (m.matches()) {
            final int tier = PetConstants.TIERS.indexOf(m.group(1));
            if (tier >= 0) {
                return m.group(2) + ";" + tier;
            }
        }
        m = RUNE.matcher(id);
        if (m.matches()) {
            return m.group(1) + "_RUNE;" + m.group(2);
        }
        m = ENCHANTMENT.matcher(id);
        if (m.matches()) {
            return m.group(1) + ";" + m.group(2);
        }
        return id;
    }

    /** A flat JSON object {@code id -> number}; anything else in it is skipped. */
    static @NotNull Map<String, Double> parseMarket(@NotNull InputStream in) throws IOException {
        final Map<String, Double> prices = new HashMap<>();
        try (JsonReader reader = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                final String id = reader.nextName();
                if (reader.peek() == JsonToken.NUMBER) {
                    final double price = reader.nextDouble();
                    if (Double.isFinite(price) && price > 0) {
                        prices.put(id, price);
                    }
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        } catch (IllegalStateException | JsonParseException e) {
            throw new IOException("unexpected market price feed", e);
        }
        if (prices.isEmpty()) {
            throw new IOException("empty market price feed");
        }
        return prices;
    }

    static @NotNull ItemCatalog parseCatalog(@NotNull InputStream in) throws IOException {
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            final NetworthCatalogResponse response = GSON.fromJson(reader, NetworthCatalogResponse.class);
            if (response == null || response.items() == null || response.items().isEmpty()) {
                throw new IOException("empty item catalog");
            }
            return CatalogItems.fromFeed(response.items());
        } catch (JsonParseException | IllegalStateException e) {
            throw new IOException("unexpected item catalog", e);
        }
    }

    private void loadDisk() {
        try {
            final byte[] body = load(MARKET_FILE);
            if (body != null) {
                market = Map.copyOf(parseMarket(new ByteArrayInputStream(body)));
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.info("[SkySens] Networth: cached market prices unreadable ({}), waiting for the backend", e.toString());
        }
        try {
            final byte[] body = load(CATALOG_FILE);
            if (body != null) {
                catalog = parseCatalog(new ByteArrayInputStream(body));
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.info("[SkySens] Networth: cached item catalog unreadable ({}), waiting for the backend", e.toString());
        }
    }

    private @Nullable byte[] load(String name) throws IOException {
        final Path file = dir.resolve(name);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            return in.readAllBytes();
        }
    }

    private void save(String name, byte[] body) {
        final Path file = dir.resolve(name);
        final Path tmp = file.resolveSibling(name + ".tmp");
        try {
            Files.createDirectories(dir);
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(tmp))) {
                out.write(body);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Networth: could not cache {}: {}", name, e.toString());
        }
    }

    private static long retryMs(Exception e) {
        if (e instanceof BackendHttpException http && http.retryAfterMs() > 0) {
            return Math.max(RETRY_MS, http.retryAfterMs());
        }
        return RETRY_MS;
    }

    private static String shortText(Exception e) {
        return e instanceof BackendHttpException http ? http.shortText() : e.toString();
    }

    private void problem(String text) {
        if (!text.equals(lastProblem)) {
            lastProblem = text;
            LOGGER.info("[SkySens] Networth prices: {} (using the last copy, trying again later)", text);
        }
    }
}
