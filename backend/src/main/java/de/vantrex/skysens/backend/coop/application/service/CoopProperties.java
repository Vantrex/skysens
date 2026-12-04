package de.vantrex.skysens.backend.coop.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.coop.*} settings, see {@code docs/architecture/bi.md#co-op-sharing}.
 *
 * @param nameLookup      how co-op member names become account UUIDs: {@code mojang} (Mojang's public profile API, the
 *                        default) or {@code offline} (offline-mode UUIDs, for dev clients; only the local profile sets
 *                        it)
 * @param mojangApiUrl    base URL of Mojang's profile API ({@code GET /users/profiles/minecraft/<name>})
 * @param lookupTimeout   connect and read timeout of one Mojang lookup
 * @param lookupCacheTtl  how long a resolved name (or "no such account") is reused
 * @param shareRateLimit  share updates ({@code PUT /coop/{profileId}/share}) per player and window
 * @param shareRateWindow length of the share rate-limit window
 */
@ConfigurationProperties("skysens.coop")
public record CoopProperties(
        @DefaultValue("mojang") NameLookupMode nameLookup,
        @DefaultValue("https://api.mojang.com") String mojangApiUrl,
        @DefaultValue("5s") Duration lookupTimeout,
        @DefaultValue("1h") Duration lookupCacheTtl,
        @DefaultValue("30") int shareRateLimit,
        @DefaultValue("10m") Duration shareRateWindow) {

    /** See {@link CoopProperties#nameLookup()}. */
    public enum NameLookupMode {
        MOJANG,
        OFFLINE
    }
}
