package de.vantrex.skysens.backend.push.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.push.*}: the WebSocket push channel, see {@code docs/architecture/patch-radar.md#push}.
 *
 * @param maxPerPlayer   open connections per player; a new one closes the oldest
 * @param maxConnections open connections in total; more are refused (the mods fall back to fetching)
 * @param maxAge         a connection is closed after this  (code 4001), so the mod reconnects with a fresh token.
 *                       Every connection is pinged every 30 s (keeps proxies from closing idle ones)
 * @param sendTimeout    a send that takes longer marks the connection as too slow and closes it
 * @param bufferBytes    messages queued per connection before it counts as too slow
 */
@ConfigurationProperties("skysens.push")
public record PushProperties(
        @DefaultValue("2") int maxPerPlayer,
        @DefaultValue("5000") int maxConnections,
        @DefaultValue("1h") Duration maxAge,
        @DefaultValue("10s") Duration sendTimeout,
        @DefaultValue("1048576") int bufferBytes) {
}
