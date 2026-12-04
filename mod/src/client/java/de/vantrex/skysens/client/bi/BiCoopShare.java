package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import com.google.gson.Gson;
import de.vantrex.skysens.client.backend.BackendAuth.Session;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.coop.CoopMemberTracker;
import de.vantrex.skysens.client.skyblock.coop.CoopRepository;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the player's co-op share grants on the backend in line with "Share with co-op" ({@code shareWithCoop}) and
 * the co-op members, see {@code docs/architecture/bi.md#co-op-sharing} (option A, owner-named grants).
 * <ul>
 *     <li>Client thread ({@link #onClientTick()}): while the co-op widget is in the tab list right now (private
 *     island) and the profile id is known, the members read from it become the wanted grant of that profile. Members
 *     only known from chat or from an earlier run are never granted.</li>
 *     <li>Uploader thread ({@link #sync}): sharing on, a wanted grant that differs from what was sent this run is sent
 *     ({@code PUT /coop/{profileId}/share} with the member names; the backend resolves them). Sharing off: every
 *     profile this account shares is sent an empty list, which removes the grants at once (own data stays).</li>
 *     <li>The profiles this account shares are kept in {@code KEY_VALUE_REPOSITORY} under
 *     {@code bi.coopShared.<playerUuid>}, so turning sharing off also withdraws after a restart or an outage.</li>
 * </ul>
 * Failures never block the event upload; they are retried with their own backoff.
 */
final class BiCoopShare {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    static final String SHARED_KEY_PREFIX = "bi.coopShared.";
    private static final Gson GSON = new Gson();
    private static final int READ_TICKS = 20;
    /** How old the tab list reading of the co-op may be (the tracker reads it once a second). */
    private static final long LIVE_MS = 2_000L;
    private static final long MIN_BACKOFF_MS = 30_000L;
    private static final long MAX_BACKOFF_MS = 10 * 60_000L;

    /** The grant wanted for one profile: lower-case profile UUID and the member names (sorted, without the player). */
    record Wanted(@NotNull String profileId, @NotNull List<String> members) {
    }

    private final Runnable wakeUploader;

    // client thread only
    private int ticks;
    private @Nullable Boolean seenShare;

    /** Written by the client thread, read by the uploader thread. */
    private volatile @Nullable Wanted wanted;

    // uploader thread only
    /** What was sent per profile in this run, for this account and backend. */
    private final Map<String, List<String>> sent = new HashMap<>();
    private @Nullable String sentFor;
    private @Nullable Boolean sentShare;
    private @Nullable Set<String> shared;
    private long retryAt;
    private long backoffMs;
    private @Nullable String loggedProblem;

    BiCoopShare(@NotNull Runnable wakeUploader) {
        this.wakeUploader = wakeUploader;
    }

    // ------------------------------------------------------------------ client thread

    /** Reads the co-op from the tab list once a second and wakes the uploader when something changed. */
    void onClientTick() {
        final boolean share = SkysensConfig.getInstance().biCategory.shareWithCoop;
        if (seenShare != null && seenShare != share) {
            wakeUploader.run(); // withdrawing (or granting) takes effect right away, not after the idle wait
        }
        seenShare = share;
        if (++ticks < READ_TICKS) {
            return;
        }
        ticks = 0;
        final CoopMemberTracker tracker = CoopMemberTracker.getInstance();
        final String profileId = ProfileService.getInstance().getCurrentProfileId();
        if (!tracker.isLive() || !EventValidator.isUuid(profileId)) {
            return;
        }
        // exactly this profile's co-op, read from the tab list just now: never another profile's cached members
        final CoopRepository.Coop coop = RepositoryRegistry.COOP_REPOSITORY == null ? null
                : RepositoryRegistry.COOP_REPOSITORY.profiles.get(profileId);
        if (coop == null || System.currentTimeMillis() - coop.lastSeenAt > LIVE_MS) {
            return;
        }
        final List<String> names = new ArrayList<>();
        for (CoopRepository.Member member : coop.members) {
            names.add(member.name);
        }
        setWanted(profileId, names);
    }

    /** Sets the wanted grant (also {@code /bidev coop}); wakes the uploader if it changed. */
    void setWanted(@NotNull String profileId, @NotNull List<String> names) {
        final List<String> sorted = names.stream().distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        final Wanted next = new Wanted(profileId.toLowerCase(Locale.ROOT), sorted);
        if (!next.equals(wanted)) {
            wanted = next;
            wakeUploader.run();
        }
    }

    // ------------------------------------------------------------------ uploader thread

    /** The backend dropped all grants of this account (delete my data): nothing is shared any more. */
    void onDataDeleted(@NotNull UUID player) {
        sent.clear();
        shared = new LinkedHashSet<>();
        persist(player, Set.of());
    }

    /** Brings the grants in line. Never throws; returns early while a failure waits for its retry. */
    void sync(@NotNull Session session, @NotNull BackendClient client, @NotNull BackendAuth auth) {
        final UUID player = session.playerUuid();
        final String scope = session.origin() + "|" + player;
        final boolean share = SkysensConfig.getInstance().biCategory.shareWithCoop;
        if (!scope.equals(sentFor) || !Objects.equals(sentShare, share)) {
            if (!scope.equals(sentFor)) {
                shared = null; // another account: its own list
            }
            sentFor = scope;
            sentShare = share;
            sent.clear();
            retryAt = 0;
            backoffMs = 0;
        }
        if (System.currentTimeMillis() < retryAt) {
            return;
        }
        try {
            if (shared == null) {
                shared = BiMigration.onClientThread("reading the co-op share state",
                        () -> parse(RepositoryRegistry.KEY_VALUE_REPOSITORY.get(SHARED_KEY_PREFIX + player)));
            }
            if (share) {
                grant(session, client, player);
            } else {
                withdrawAll(session, client, player);
            }
            backoffMs = 0;
            loggedProblem = null;
        } catch (IOException e) {
            if (e instanceof BackendHttpException http && http.status() == 401) {
                auth.invalidate(); // the uploader logs in again
            }
            final long retryAfter = e instanceof BackendHttpException http ? http.retryAfterMs() : -1;
            backoffMs = backoffMs == 0 ? MIN_BACKOFF_MS : Math.min(MAX_BACKOFF_MS, backoffMs * 2);
            retryAt = System.currentTimeMillis() + Math.max(backoffMs, retryAfter);
            final String problem = e instanceof BackendHttpException http ? http.shortText()
                    : Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName());
            if (!problem.equals(loggedProblem)) {
                loggedProblem = problem;
                LOGGER.warn("[SkySens] BI: updating the co-op share failed ({}), retrying later", problem);
            }
        }
    }

    private void grant(Session session, BackendClient client, UUID player) throws IOException {
        final Wanted target = wanted;
        if (target == null || target.members().equals(sent.get(target.profileId()))) {
            return;
        }
        final Set<String> profiles = Objects.requireNonNull(shared);
        if (target.members().isEmpty() && !profiles.contains(target.profileId())) {
            sent.put(target.profileId(), target.members()); // solo profile, nothing shared: nothing to send
            return;
        }
        final ShareResult result = put(session, client, target.profileId(), target.members());
        sent.put(target.profileId(), target.members());
        final boolean granted = result.granted() != null && !result.granted().isEmpty();
        if (granted ? profiles.add(target.profileId()) : profiles.remove(target.profileId())) {
            persist(player, profiles);
        }
        if (result.unresolved() != null && !result.unresolved().isEmpty()) {
            LOGGER.info("[SkySens] BI: co-op members without a Minecraft account were not shared with: {}",
                    result.unresolved());
        }
        LOGGER.info("[SkySens] BI: sharing profile {} with {} co-op member(s)", target.profileId(),
                result.granted() == null ? 0 : result.granted().size());
    }

    private void withdrawAll(Session session, BackendClient client, UUID player) throws IOException {
        final Set<String> profiles = Objects.requireNonNull(shared);
        for (String profileId : List.copyOf(profiles)) {
            put(session, client, profileId, List.of());
            profiles.remove(profileId);
            persist(player, profiles);
            LOGGER.info("[SkySens] BI: stopped sharing profile {} with the co-op", profileId);
        }
    }

    private static ShareResult put(Session session, BackendClient client, String profileId, List<String> members)
            throws IOException {
        return client.put(session.origin(), ApiPaths.coopShare(profileId), session.token(),
                GSON.toJson(new ShareRequest(members)), ShareResult.class);
    }

    private static void persist(UUID player, Set<String> profiles) {
        final String value = String.join(",", profiles);
        Minecraft.getInstance().execute(() -> {
            if (value.isEmpty()) {
                RepositoryRegistry.KEY_VALUE_REPOSITORY.remove(SHARED_KEY_PREFIX + player);
            } else {
                RepositoryRegistry.KEY_VALUE_REPOSITORY.put(SHARED_KEY_PREFIX + player, value);
            }
            RepositoryRegistry.saveRepository(RepositoryRegistry.KEY_VALUE_REPOSITORY);
        });
    }

    private static Set<String> parse(@Nullable Object value) {
        final Set<String> profiles = new LinkedHashSet<>();
        if (value instanceof String text && !text.isBlank()) {
            Arrays.stream(text.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(profiles::add);
        }
        return profiles;
    }
}
