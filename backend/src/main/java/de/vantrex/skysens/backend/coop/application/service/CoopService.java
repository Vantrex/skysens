package de.vantrex.skysens.backend.coop.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.coop.application.port.in.ShareProfileUseCase;
import de.vantrex.skysens.backend.coop.application.port.out.CoopGrantVerifier;
import de.vantrex.skysens.backend.coop.application.port.out.CoopShareRepository;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.CoopMemberDto;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Co-op share grants (option A, owner-named): the owner's client names the co-op members, the backend resolves the
 * names to accounts, lets {@link CoopGrantVerifier} check them and stores exactly those. See
 * {@code docs/architecture/bi.md#co-op-sharing}.
 */
@Service
public class CoopService implements ShareProfileUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(CoopService.class);
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Comparator<CoopMember> BY_NAME = Comparator
            .comparing((CoopMember m) -> m.name().toLowerCase(Locale.ROOT))
            .thenComparing(m -> m.uuid().toString());

    private final CoopShareRepository shares;
    private final RecordPlayerUseCase players;
    private final PlayerNamesQuery playerNames;
    private final NameLookup names;
    private final CoopGrantVerifier verifier;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final RateLimiter rateLimiter;
    private final int shareRateLimit;

    CoopService(CoopShareRepository shares, RecordPlayerUseCase players, PlayerNamesQuery playerNames,
            NameLookup names, CoopGrantVerifier verifier, TransactionTemplate transactions, Clock clock,
            CoopProperties properties) {
        this.shares = shares;
        this.players = players;
        this.playerNames = playerNames;
        this.names = names;
        this.verifier = verifier;
        this.transactions = transactions;
        this.clock = clock;
        this.rateLimiter = new RateLimiter(clock, properties.shareRateWindow());
        this.shareRateLimit = properties.shareRateLimit();
    }

    @Override
    public CoopStateDto state(AuthenticatedPlayer caller, UUID profileId) {
        List<CoopMemberDto> grantedTo = dtos(shares.grantedBy(caller.uuid(), profileId));
        return new CoopStateDto(profileId.toString(), !grantedTo.isEmpty(), grantedTo,
                dtos(sharedWith(caller.uuid(), profileId)));
    }

    /** The owners who share the profile with {@code member}, with the name of their last login, by name. */
    private List<CoopMember> sharedWith(UUID member, UUID profileId) {
        List<UUID> owners = shares.ownersSharingWith(member, profileId);
        // Every owner has a player row (foreign key), so every owner has a name.
        Map<UUID, String> ownerNames = playerNames.names(owners);
        return owners.stream()
                .filter(ownerNames::containsKey)
                .map(owner -> new CoopMember(owner, ownerNames.get(owner)))
                .sorted(BY_NAME)
                .toList();
    }

    /**
     * An empty list stops sharing at once and needs no lookup. If the name lookup is unavailable, the old grant stays
     * as it was (503, the client retries), so a Mojang outage never revokes access.
     */
    @Override
    public ShareResult share(AuthenticatedPlayer caller, UUID profileId, List<String> members) {
        List<String> requested = requestedNames(caller, members);

        List<CoopMember> granted = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        if (!requested.isEmpty()) {
            // only grants are limited (they cost Mojang lookups); stopping to share always works
            rateLimiter.acquire("share:" + caller.uuid(), shareRateLimit);
            Map<String, CoopMember> resolved;
            try {
                resolved = names.resolve(requested);
            } catch (NameLookup.LookupUnavailableException e) {
                LOG.warn("Co-op name lookup failed: {}", e.getMessage());
                throw new ApiException(ApiException.Status.SERVICE_UNAVAILABLE, ApiErrorCodes.UNAVAILABLE,
                        "Name lookup unavailable, try again later", 60);
            }
            Map<UUID, CoopMember> byUuid = new LinkedHashMap<>();
            for (String name : requested) {
                CoopMember member = resolved.get(name);
                if (member == null) {
                    unresolved.add(name);
                } else if (!member.uuid().equals(caller.uuid())) {
                    byUuid.putIfAbsent(member.uuid(), member);
                }
            }
            List<CoopMember> candidates = List.copyOf(byUuid.values());
            granted.addAll(verifier.verify(caller.uuid(), profileId, candidates));
            for (CoopMember member : candidates) {
                if (!granted.contains(member)) {
                    unresolved.add(member.name());
                }
            }
        }
        transactions.executeWithoutResult(status -> {
            // the grant references the owner's player row; it exists after any login, this keeps it so after a reset
            players.recordSeen(caller.uuid(), caller.name(), clock.instant());
            shares.replace(profileId, caller.uuid(), granted, clock.instant());
        });
        LOG.info("Player {} shares profile {} with {} member(s)", caller.uuid(), profileId, granted.size());
        return new ShareResult(dtos(granted), unresolved);
    }

    /** Validated, de-duplicated (case-insensitively) names without the caller's own. */
    private static List<String> requestedNames(AuthenticatedPlayer caller, List<String> members) {
        if (members == null) {
            throw ApiException.invalid("members is required (an empty list stops sharing)");
        }
        if (members.size() > ShareRequest.MAX_MEMBERS) {
            throw ApiException.invalid("At most " + ShareRequest.MAX_MEMBERS + " members");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String name : members) {
            if (name == null || !NAME.matcher(name).matches()) {
                throw ApiException.invalid(
                        "members must be Minecraft names (1-16 characters of A-Z, a-z, 0-9 and _)");
            }
            String key = name.toLowerCase(Locale.ROOT);
            if (!key.equals(caller.name().toLowerCase(Locale.ROOT)) && seen.add(key)) {
                result.add(name);
            }
        }
        return result;
    }

    private static List<CoopMemberDto> dtos(List<CoopMember> members) {
        return members.stream().map(m -> new CoopMemberDto(m.uuid().toString(), m.name())).toList();
    }

    @Scheduled(fixedDelayString = "PT1M")
    void purgeExpired() {
        rateLimiter.purgeExpired();
    }
}
