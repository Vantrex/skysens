package de.vantrex.skysens.backend.networth.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.networth.hypixel.*}: the Networth (API) view (T085). The Hypixel key and its budget are progress's
 * ({@code skysens.hypixel.*}).
 *
 * @param ttl          how long a computed profile is served from memory
 * @param fetchLimit   fetches a player may start per {@link #window} (each costs one or two requests of the key)
 * @param pollLimit    calls of the endpoint per player and {@link #window}
 * @param window       window of both limits
 * @param failureHold  how long a failed fetch is answered as failed before the next one may start (at least)
 * @param bazaarTtl    how long the public bazaar prices are reused
 * @param threads      fetches running at the same time
 */
@ConfigurationProperties("skysens.networth.hypixel")
public record HypixelNetworthProperties(
        @DefaultValue("2m") Duration ttl,
        @DefaultValue("5") int fetchLimit,
        @DefaultValue("300") int pollLimit,
        @DefaultValue("10m") Duration window,
        @DefaultValue("10s") Duration failureHold,
        @DefaultValue("5m") Duration bazaarTtl,
        @DefaultValue("2") int threads) {
}
