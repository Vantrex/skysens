package de.vantrex.skysens.backend.prices.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.prices.*} settings of the price feed, see {@code docs/architecture/networth.md#price-feed-backend}.
 *
 * @param enabled          whether the backend downloads the feeds; off in tests (they call the service with mocked
 *                         sources). The endpoints serve the stored copy either way
 * @param marketUrl        SkyHelper's market price list
 * @param itemsUrl         Hypixel's public items resource (no key)
 * @param marketInterval   how often the market prices are downloaded
 * @param catalogInterval  how often the items resource is downloaded
 * @param retry            how long after a failed download it is tried again
 * @param connectTimeout   connect timeout of one download
 * @param readTimeout      read timeout of one download
 * @param maxBodyBytes     a larger answer is refused (today: market about 0.8 MB, items about 5 MB)
 * @param minMarketEntries a market list with fewer prices is treated as broken (today about 14,700)
 * @param minCatalogItems  an items list with fewer items is treated as broken (today about 5,700)
 */
@ConfigurationProperties("skysens.prices")
public record PriceFeedProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("https://raw.githubusercontent.com/SkyHelperBot/Prices/main/pricesV2.json") String marketUrl,
        @DefaultValue("https://api.hypixel.net/v2/resources/skyblock/items") String itemsUrl,
        @DefaultValue("5m") Duration marketInterval,
        @DefaultValue("1h") Duration catalogInterval,
        @DefaultValue("1m") Duration retry,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("30s") Duration readTimeout,
        @DefaultValue("33554432") long maxBodyBytes,
        @DefaultValue("5000") int minMarketEntries,
        @DefaultValue("2000") int minCatalogItems) {
}
