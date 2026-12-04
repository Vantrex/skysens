package de.vantrex.skysens.backend.progress.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.hypixel.*} settings, see {@code docs/architecture/bi.md#collections-and-minions} and
 * {@code docs/testing.md#backend-configuration}.
 *
 * @param apiKey            the Hypixel API key ({@code SKYSENS_HYPIXEL_API_KEY}); empty = the feature is off. Never
 *                          logged: {@link #toString()} masks it
 * @param baseUrl           Hypixel API origin
 * @param connectTimeout    connect timeout of one Hypixel request
 * @param readTimeout       read timeout of one Hypixel request (a profiles answer can be several MB)
 * @param rateLimitRequests requests per window granted to the key; Hypixel's {@code RateLimit-Limit} header wins
 * @param rateLimitWindow   length of Hypixel's rate-limit window
 * @param budgetShare       share of the limit this feature may use, (0, 1]
 * @param minRefresh        how old a player's (or a co-op member's) data must be before Hypixel is asked again
 * @param negativeRefresh   the same for negative results (no SkyBlock profile, Collections API off on the selected
 *                          profile): shorter, so a new profile or a changed setting shows up sooner; at most
 *                          {@link #minRefresh}
 * @param queueSize         players waiting for a fetch at most; beyond that 429
 * @param playerRequests    calls of the endpoint per player and {@link #playerWindow}
 * @param playerWindow      window of {@link #playerRequests}
 * @param keyInvalidPause   pause of all fetches after Hypixel refused the key
 * @param errorRetry        how long a player whose fetch Hypixel refused (400, 422) waits before the next one
 * @param resourcesTtl      how long the collection and minion lists are reused
 * @param retention         stored data not read for this long is deleted
 */
@ConfigurationProperties("skysens.hypixel")
public record HypixelProperties(
        @DefaultValue("") String apiKey,
        @DefaultValue("https://api.hypixel.net") String baseUrl,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout,
        @DefaultValue("300") int rateLimitRequests,
        @DefaultValue("5m") Duration rateLimitWindow,
        @DefaultValue("0.8") double budgetShare,
        @DefaultValue("60m") Duration minRefresh,
        @DefaultValue("10m") Duration negativeRefresh,
        @DefaultValue("200") int queueSize,
        @DefaultValue("60") int playerRequests,
        @DefaultValue("10m") Duration playerWindow,
        @DefaultValue("30m") Duration keyInvalidPause,
        @DefaultValue("5m") Duration errorRetry,
        @DefaultValue("24h") Duration resourcesTtl,
        @DefaultValue("30d") Duration retention) {

    public HypixelProperties {
        apiKey = apiKey == null ? "" : apiKey.strip();
        if (negativeRefresh.compareTo(minRefresh) > 0) {
            negativeRefresh = minRefresh;
        }
    }

    /** Whether a key is set. */
    public boolean hasKey() {
        return !apiKey.isEmpty();
    }

    /** Never prints the key. */
    @Override
    public String toString() {
        return "HypixelProperties[apiKey=" + (hasKey() ? "<set>" : "<none>") + ", baseUrl=" + baseUrl
                + ", rateLimit=" + rateLimitRequests + "/" + rateLimitWindow + ", budgetShare=" + budgetShare
                + ", minRefresh=" + minRefresh + ", negativeRefresh=" + negativeRefresh
                + ", queueSize=" + queueSize + "]";
    }
}
