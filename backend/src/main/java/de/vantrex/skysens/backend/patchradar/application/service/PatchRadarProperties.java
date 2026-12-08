package de.vantrex.skysens.backend.patchradar.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.patch-radar.*} settings, see {@code docs/architecture/patch-radar.md}.
 *
 * @param enabled         whether the backend polls the forum; off in tests (they call the service with a fake forum).
 *                        The endpoint serves the stored notes either way
 * @param alphaFeedUrl    RSS feed of the SkyBlock Alpha Network forum
 * @param liveFeedUrl     RSS feed of the SkyBlock Patch Notes forum
 * @param userAgent       {@code User-Agent} of every forum request
 * @param interval        how often each feed is requested (conditional GET)
 * @param maxBackoff      longest wait after repeated feed failures (the wait doubles from {@code interval})
 * @param threadGap       at least this long between two thread page requests
 * @param threadRetry     wait before a failed thread page is asked again (times the attempts so far)
 * @param threadAttempts  failed thread page requests after which the note is stored from the feed's cut-off copy
 * @param incompleteRetry how often the thread page of such a note is asked again
 * @param connectTimeout  connect timeout of one request
 * @param readTimeout     read timeout of one request
 * @param maxBodyBytes    a larger answer is refused (today: feed about 30 KB, thread page about 250 KB)
 * @param bazaarTtl       how long the bazaar prices behind the suggestions are reused (loaded only when needed)
 * @param minWeeklyCoins  a bazaar product gets suggestions only with at least this many coins traded per week on
 *                        its thinner side
 * @param requestsPerMinute public {@code GET /public/patch-notes} requests per address and minute (304s count)
 */
@ConfigurationProperties("skysens.patch-radar")
public record PatchRadarProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("https://hypixel.net/skyblock-alpha/index.rss") String alphaFeedUrl,
        @DefaultValue("https://hypixel.net/forums/skyblock-patch-notes.158/index.rss") String liveFeedUrl,
        @DefaultValue("SkySens-Backend/1.0 (SkyBlock mod; patch notes, one request for all users; "
                + "+https://github.com/Vantrex/skysens)") String userAgent,
        @DefaultValue("3m") Duration interval,
        @DefaultValue("30m") Duration maxBackoff,
        @DefaultValue("10s") Duration threadGap,
        @DefaultValue("1m") Duration threadRetry,
        @DefaultValue("3") int threadAttempts,
        @DefaultValue("1h") Duration incompleteRetry,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout,
        @DefaultValue("4194304") long maxBodyBytes,
        @DefaultValue("5m") Duration bazaarTtl,
        @DefaultValue("10000000") double minWeeklyCoins,
        @DefaultValue("30") int requestsPerMinute) {
}
