package de.vantrex.skysens.client.integration.hypixel;

import de.vantrex.skysens.client.skyblock.price.BazaarQuote;
import de.vantrex.skysens.client.skyblock.price.ItemPriceProvider;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.util.ChatUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SkySens' own price data, used when SkyHanni is not installed:
 * <ul>
 *     <li>item names to ids: Hypixel's item list (loaded once)</li>
 *     <li>bazaar instant sell prices: Hypixel's bazaar API</li>
 *     <li>lowest BIN prices: EliteSkyblock's lowest BIN API (also used by SkyHanni), keyed by NEU item id,
 *     pets as {@code ENDER_DRAGON;4}</li>
 * </ul>
 * Prices are refreshed every {@value #PRICE_MAX_AGE_MS} ms while something asks for them.
 */
public final class HypixelPriceProvider implements ItemPriceProvider {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final String ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items";
    private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static final String LOWEST_BIN_URL = "https://api.eliteskyblock.com/resources/auctions/neu?mode=smooth";
    private static final long PRICE_MAX_AGE_MS = 5 * 60 * 1000;
    private static final long RETRY_AFTER_ERROR_MS = 60 * 1000;
    private static final List<String> PET_RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile Map<String, String> idByName = Map.of();
    /** Ids of items that can't be traded, e.g. Carnival Tickets. */
    private volatile Set<String> soulboundIds = Set.of();
    private volatile Map<String, Double> bazaarPrices = Map.of();
    /** Both sides of the bazaar by product id, see {@link BazaarQuote}. */
    private volatile Map<String, BazaarQuote> bazaarQuotes = Map.of();
    /** What an NPC pays per item, by item id ({@code npc_sell_price} of Hypixel's item list). */
    private volatile Map<String, Double> npcSellPrices = Map.of();
    private volatile Map<String, Double> lowestBins = Map.of();
    private volatile long nextRefreshAt;

    @Override
    public @NotNull String name() {
        return "SkySens";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    /** Loads the data once, so the first lookup already has prices. Later refreshes happen on lookup. */
    public void prefetch() {
        if (this.nextRefreshAt == 0) {
            this.refresh();
        }
    }

    @Override
    public void refresh() {
        if (System.currentTimeMillis() < this.nextRefreshAt || !this.refreshing.compareAndSet(false, true)) {
            return;
        }
        SkysensClient.SCHEDULER.execute(() -> {
            boolean failed = false;
            try {
                if (this.idByName.isEmpty()) {
                    this.loadItems();
                }
                this.loadBazaar();
                this.lowestBins = this.loadLowestBins();
            } catch (Exception e) {
                failed = true;
                LOGGER.warn("Could not load item prices", e);
            } finally {
                this.nextRefreshAt = System.currentTimeMillis() + (failed ? RETRY_AFTER_ERROR_MS : PRICE_MAX_AGE_MS);
                this.refreshing.set(false);
            }
        });
    }

    @Override
    public @NotNull OptionalDouble price(@NotNull String itemName) {
        this.refresh();
        final String id = this.toId(itemName);
        return id == null ? OptionalDouble.empty() : this.lookUp(id);
    }

    /** Price by item id: bazaar ids ("ENCHANTMENT_ULTIMATE_WISDOM_2", "ESSENCE_WITHER") or NEU lowest BIN ids. */
    public @NotNull OptionalDouble priceById(@NotNull String id) {
        this.refresh();
        return this.lookUp(id);
    }

    /** Both bazaar sides of a product id ("FLAWED_RUBY_GEM"), empty if it isn't on the bazaar (or the prices aren't loaded yet). */
    public @NotNull Optional<BazaarQuote> bazaarQuote(@NotNull String id) {
        this.refresh();
        return Optional.ofNullable(this.bazaarQuotes.get(bazaarId(id)));
    }

    /** What an NPC pays for one item by id, empty if none buys it (or the item list isn't loaded yet). */
    public @NotNull OptionalDouble npcSellPrice(@NotNull String id) {
        this.refresh();
        final Double price = this.npcSellPrices.get(id);
        return price == null ? OptionalDouble.empty() : OptionalDouble.of(price);
    }

    /**
     * The lowest BIN of a NEU id ({@code HYPERION}, {@code ENDER_DRAGON;4}), without the bazaar and without the
     * soulbound rule of {@link #priceById}: the networth fallback counts soulbound items at their market price. Empty if
     * there is no such auction price (yet).
     */
    public @NotNull OptionalDouble lowestBin(@NotNull String id) {
        this.refresh();
        final Double bin = this.lowestBins.get(id);
        return bin != null && bin > 0 ? OptionalDouble.of(bin) : OptionalDouble.empty();
    }

    /** Whether the lowest BIN prices were loaded at least once. */
    public boolean hasLowestBins() {
        return !this.lowestBins.isEmpty();
    }

    /**
     * The id an item is listed under on the bazaar: the Nether Star item is {@code NETHER_STAR} (soulbound), but the bazaar
     * trades it as {@code CORRUPTED_NETHER_STAR}.
     */
    static String bazaarId(String id) {
        return id.equals("NETHER_STAR") ? "CORRUPTED_NETHER_STAR" : id;
    }

    private OptionalDouble lookUp(String itemId) {
        final String id = bazaarId(itemId);
        final Double bazaar = this.bazaarPrices.get(id);
        if (bazaar != null && bazaar > 0) {
            return OptionalDouble.of(bazaar);
        }
        final Double bin = this.lowestBins.get(id);
        if (bin != null && bin > 0) {
            return OptionalDouble.of(bin);
        }
        // a bazaar item without buy orders (e.g. Scorched Books) can't be insta-sold, it's worth nothing right now
        if (bazaar != null) {
            return OptionalDouble.of(0);
        }
        // a soulbound item can't be sold at all; a few are on the market anyway, so only once the prices are loaded
        return !this.bazaarPrices.isEmpty() && !this.lowestBins.isEmpty() && this.soulboundIds.contains(id)
                ? OptionalDouble.of(0)
                : OptionalDouble.empty();
    }

    private @Nullable String toId(String itemName) {
        final String id = this.idByName.get(normalize(itemName));
        if (id != null) {
            return id;
        }
        // pets aren't in Hypixel's item list: "Legendary Ender Dragon" -> "ENDER_DRAGON;4"
        final String[] parts = itemName.trim().split(" ", 2);
        if (parts.length == 2) {
            final int rarity = PET_RARITIES.indexOf(parts[0].toUpperCase(Locale.ROOT));
            if (rarity >= 0) {
                final String petId = parts[1].replaceAll("[^A-Za-z0-9]+", "_").toUpperCase(Locale.ROOT) + ";" + rarity;
                if (this.lowestBins.containsKey(petId)) {
                    return petId;
                }
            }
        }
        return null;
    }

    private static String normalize(String name) {
        return ChatUtil.strip(name).toLowerCase(Locale.ROOT);
    }

    /** Item names to ids and the soulbound ids, from Hypixel's item list. */
    private void loadItems() throws Exception {
        final Map<String, String> ids = new HashMap<>();
        final Set<String> soulbound = new HashSet<>();
        final Map<String, Double> npcPrices = new HashMap<>();
        for (final JsonElement element : this.getJson(ITEMS_URL).getAsJsonArray("items")) {
            final JsonObject item = element.getAsJsonObject();
            if (item.has("name") && item.has("id")) {
                final String id = item.get("id").getAsString();
                // first one wins, so a rare duplicate name doesn't replace the common item
                ids.putIfAbsent(normalize(item.get("name").getAsString()), id);
                if (item.has("npc_sell_price")) {
                    npcPrices.put(id, item.get("npc_sell_price").getAsDouble());
                }
                if (item.has("soulbound")) {
                    soulbound.add(id);
                }
            }
        }
        this.npcSellPrices = npcPrices;
        // ids last, it's what marks the item list as loaded
        this.soulboundIds = soulbound;
        this.idByName = ids;
    }

    private void loadBazaar() throws Exception {
        final Map<String, Double> prices = new HashMap<>();
        final Map<String, BazaarQuote> quotes = new HashMap<>();
        for (final Map.Entry<String, JsonElement> product : this.getJson(BAZAAR_URL).getAsJsonObject("products").entrySet()) {
            final JsonObject status = product.getValue().getAsJsonObject().getAsJsonObject("quick_status");
            if (status != null && status.has("sellPrice")) {
                prices.put(product.getKey(), status.get("sellPrice").getAsDouble());
                quotes.put(product.getKey(), new BazaarQuote(status.get("sellPrice").getAsDouble(),
                        status.has("buyPrice") ? status.get("buyPrice").getAsDouble() : 0));
            }
        }
        this.bazaarQuotes = quotes;
        this.bazaarPrices = prices;
    }

    private Map<String, Double> loadLowestBins() throws Exception {
        final Map<String, Double> prices = new HashMap<>();
        for (final Map.Entry<String, JsonElement> entry : this.getJson(LOWEST_BIN_URL).entrySet()) {
            if (entry.getValue().isJsonPrimitive()) {
                prices.put(entry.getKey(), entry.getValue().getAsDouble());
            }
        }
        return prices;
    }

    private JsonObject getJson(String url) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SkySens")
                .GET()
                .build();
        final HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException(url + " returned HTTP " + response.statusCode());
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

}
