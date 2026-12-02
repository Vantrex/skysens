package de.vantrex.skysens.backend.coop;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.player.PlayerRepository;
import de.vantrex.skysens.backend.query.QueryParser;
import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.backend.web.RateLimiter;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.CoopMemberDto;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Co-op share grants (option A, owner-named): the owner's client names the co-op members, the backend resolves the
 * names to accounts, lets {@link CoopGrantVerifier} check them and stores exactly those. See
 * {@code docs/architecture/bi.md#co-op-sharing}.
 */
@Service
public class CoopService {

    private static final Logger LOG = LoggerFactory.getLogger(CoopService.class);
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final String PROFILE_ID = "profileId";

    private final CoopShareRepository shares;
    private final PlayerRepository players;
    private final NameLookup names;
    private final CoopGrantVerifier verifier;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final RateLimiter rateLimiter;
    private final int shareRateLimit;

    public CoopService(CoopShareRepository shares, PlayerRepository players, NameLookup names,
            CoopGrantVerifier verifier, TransactionTemplate transactions, Clock clock, CoopProperties properties) {
        this.shares = shares;
        this.players = players;
        this.names = names;
        this.verifier = verifier;
        this.transactions = transactions;
        this.clock = clock;
        this.rateLimiter = new RateLimiter(clock, properties.shareRateWindow());
        this.shareRateLimit = properties.shareRateLimit();
    }

    /** {@code GET /coop/{profileId}}. */
    public CoopStateDto state(AuthenticatedPlayer caller, String profile) {
        UUID profileId = QueryParser.uuid(PROFILE_ID, profile);
        List<CoopMemberDto> grantedTo = dtos(shares.grantedBy(caller.uuid(), profileId));
        return new CoopStateDto(profileId.toString(), !grantedTo.isEmpty(), grantedTo,
                dtos(shares.sharedWith(caller.uuid(), profileId)));
    }

    /**
     * {@code PUT /coop/{profileId}/share}: replaces the caller's grant. An empty list stops sharing at once and needs
     * no lookup. If the name lookup is unavailable, the old grant stays as it was (503, the client retries), so a
     * Mojang outage never revokes access.
     */
    public ShareResult share(AuthenticatedPlayer caller, String profile, ShareRequest request) {
        UUID profileId = QueryParser.uuid(PROFILE_ID, profile);
        List<String> requested = requestedNames(caller, request);

        List<CoopShareRepository.Member> granted = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        if (!requested.isEmpty()) {
            // only grants are limited (they cost Mojang lookups); stopping to share always works
            rateLimiter.acquire("share:" + caller.uuid(), shareRateLimit);
            Map<String, CoopShareRepository.Member> resolved;
            try {
                resolved = names.resolve(requested);
            } catch (NameLookup.LookupUnavailableException e) {
                LOG.warn("Co-op name lookup failed: {}", e.getMessage());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ApiErrorCodes.UNAVAILABLE,
                        "Name lookup unavailable, try again later", 60);
            }
            Map<UUID, CoopShareRepository.Member> byUuid = new LinkedHashMap<>();
            for (String name : requested) {
                CoopShareRepository.Member member = resolved.get(name);
                if (member == null) {
                    unresolved.add(name);
                } else if (!member.uuid().equals(caller.uuid())) {
                    byUuid.putIfAbsent(member.uuid(), member);
                }
            }
            List<CoopShareRepository.Member> candidates = List.copyOf(byUuid.values());
            granted.addAll(verifier.verify(caller.uuid(), profileId, candidates));
            for (CoopShareRepository.Member member : candidates) {
                if (!granted.contains(member)) {
                    unresolved.add(member.name());
                }
            }
        }
        transactions.executeWithoutResult(status -> {
            // the grant references the owner's player row; it exists after any login, this keeps it so after a reset
            players.upsert(caller.uuid(), caller.name(), clock.instant());
            shares.replace(profileId, caller.uuid(), granted, clock.instant());
        });
        LOG.info("Player {} shares profile {} with {} member(s)", caller.uuid(), profileId, granted.size());
        return new ShareResult(dtos(granted), unresolved);
    }

    /** Validated, de-duplicated (case-insensitively) names without the caller's own. */
    private static List<String> requestedNames(AuthenticatedPlayer caller, ShareRequest request) {
        if (request == null || request.members() == null) {
            throw QueryParser.invalid("members is required (an empty list stops sharing)");
        }
        if (request.members().size() > ShareRequest.MAX_MEMBERS) {
            throw QueryParser.invalid("At most " + ShareRequest.MAX_MEMBERS + " members");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String name : request.members()) {
            if (name == null || !NAME.matcher(name).matches()) {
                throw QueryParser.invalid("members must be Minecraft names (1-16 characters of A-Z, a-z, 0-9 and _)");
            }
            String key = name.toLowerCase(Locale.ROOT);
            if (!key.equals(caller.name().toLowerCase(Locale.ROOT)) && seen.add(key)) {
                result.add(name);
            }
        }
        return result;
    }

    private static List<CoopMemberDto> dtos(List<CoopShareRepository.Member> members) {
        return members.stream().map(m -> new CoopMemberDto(m.uuid().toString(), m.name())).toList();
    }

    @Scheduled(fixedDelayString = "PT1M")
    void purgeExpired() {
        rateLimiter.purgeExpired();
    }
}
