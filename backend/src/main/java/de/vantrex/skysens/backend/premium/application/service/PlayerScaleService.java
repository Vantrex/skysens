package de.vantrex.skysens.backend.premium.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.backend.premium.application.port.in.PlayerScaleUseCase;
import de.vantrex.skysens.backend.premium.application.port.in.PremiumQuery;
import de.vantrex.skysens.backend.premium.application.port.out.PlayerScaleRepository;
import de.vantrex.skysens.backend.premium.application.port.out.PremiumRepository;
import de.vantrex.skysens.backend.premium.domain.SharedScale;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Shared player scales (T053, {@code docs/architecture/shared-player-scale.md}). Premium players set or clear their
 * own scale; everyone reads the list of premium players' scales. The list is built from the database at most once
 * per {@link #CACHE_TTL} (and after a change through this backend), so the public endpoint costs a memory read; a
 * premium row changed by hand in the database shows within {@link #CACHE_TTL}.
 */
@Service
public class PlayerScaleService implements PlayerScaleUseCase, PremiumQuery {

    /** How long a built list is served before it is read from the database again. */
    public static final Duration CACHE_TTL = Duration.ofSeconds(30);
    /** Writes per player and {@link #RATE_WINDOW}; the mod debounces, so this only stops a misbehaving client. */
    static final int WRITES_PER_WINDOW = 30;
    static final Duration RATE_WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final PremiumRepository premium;
    private final PlayerScaleRepository scales;
    private final RecordPlayerUseCase players;
    private final RateLimiter rateLimiter;
    private volatile Snapshot snapshot;
    /** Counts writes, so a list read from the database before a write is never stored as fresh after it. */
    private final AtomicLong writes = new AtomicLong();

    PlayerScaleService(Clock clock, PremiumRepository premium, PlayerScaleRepository scales,
            RecordPlayerUseCase players) {
        this.clock = clock;
        this.premium = premium;
        this.scales = scales;
        this.players = players;
        this.rateLimiter = new RateLimiter(clock, RATE_WINDOW);
    }

    @Override
    public boolean isPremium(UUID player) {
        return premium.isPremium(player);
    }

    @Override
    public void share(AuthenticatedPlayer caller, Float scale) {
        rateLimiter.acquire("scale:" + caller.uuid(), WRITES_PER_WINDOW);
        if (!premium.isPremium(caller.uuid())) {
            throw new ApiException(ApiException.Status.FORBIDDEN, ApiErrorCodes.NOT_PREMIUM,
                    "Only premium players can share their player scale");
        }
        if (!PlayerScaleRequest.isValid(scale)) {
            throw ApiException.invalid(
                    "scale must be between " + PlayerScaleRequest.MIN_SCALE + " and " + PlayerScaleRequest.MAX_SCALE);
        }
        Instant now = clock.instant();
        // No transaction: both writes are idempotent, and the cache is dropped after the row is committed.
        players.recordSeen(caller.uuid(), caller.name(), now);
        scales.put(caller.uuid(), scale, now);
        invalidate();
    }

    @Override
    public void clear(AuthenticatedPlayer caller) {
        rateLimiter.acquire("scale:" + caller.uuid(), WRITES_PER_WINDOW);
        if (scales.delete(caller.uuid())) {
            invalidate();
        }
    }

    /** The public list, from the cache when it is fresh. */
    @Override
    public Snapshot shared() {
        Snapshot current = snapshot;
        Instant now = clock.instant();
        if (current != null && now.isBefore(current.builtAt().plus(CACHE_TTL))) {
            return current;
        }
        synchronized (this) {
            current = snapshot;
            if (current != null && now.isBefore(current.builtAt().plus(CACHE_TTL))) {
                return current;
            }
            long writesBefore = writes.get();
            current = build(now);
            if (writes.get() == writesBefore) {
                // a write during the build may be missing from it: serve it once, build again on the next call
                snapshot = current;
            }
            return current;
        }
    }

    private void invalidate() {
        writes.incrementAndGet();
        snapshot = null;
    }

    private Snapshot build(Instant now) {
        Map<String, Float> byPlayer = new LinkedHashMap<>();
        for (SharedScale shared : scales.premiumScales()) {
            byPlayer.put(shared.player().toString(), shared.scale());
        }
        List<String> premiumPlayers = premium.all().stream().map(UUID::toString).toList();
        StringBuilder canonical = new StringBuilder();
        byPlayer.forEach((player, scale) -> canonical.append(player).append('=')
                .append(Float.floatToIntBits(scale)).append(';'));
        canonical.append('|');
        premiumPlayers.forEach(player -> canonical.append(player).append(';'));
        return new Snapshot(new SharedPlayerScales(byPlayer, premiumPlayers), etag(canonical.toString()), now);
    }

    private static String etag(String canonical) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest, 0, 16) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Scheduled(fixedDelayString = "PT1M")
    void purgeExpired() {
        rateLimiter.purgeExpired();
    }
}
