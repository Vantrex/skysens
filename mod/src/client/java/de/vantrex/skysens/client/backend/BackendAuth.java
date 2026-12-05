package de.vantrex.skysens.client.backend;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.exceptions.InvalidCredentialsException;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The mod's login to the SkySens backend, shared by every feature that needs one (BI, Collections, premium, shared
 * player scale): Mojang's session handshake once, then renewals of the backend's own token without Mojang. The token
 * is kept <b>in memory only</b>. See {@code docs/architecture/bi.md#auth}. Blocks on network, so it is only called on
 * worker threads. Thread-safe: {@link #session} is single-flight, concurrent callers share one login or renewal.
 * <p>
 * Login (handshake):
 * <ol>
 *     <li>{@code POST /auth/challenge {username}}: first, so a backend that is down never costs a Mojang call.</li>
 *     <li>{@code serverId = JoinHash.of(backendOrigin, nonce)}: derived by the client, a backend string is never
 *     passed to Mojang unchanged.</li>
 *     <li>{@code Minecraft.services().sessionService().joinServer(profileId, accessToken, serverId)}: authlib's
 *     {@code MinecraftSessionService}, the call vanilla makes when joining a server
 *     ({@code ClientHandshakePacketListenerImpl.authenticateServer}). The access token goes to Mojang only.</li>
 *     <li>{@code POST /auth/verify {challengeId}} returns the backend token.</li>
 * </ol>
 * Renewal: {@code POST /auth/refresh} with the current, still valid backend token as bearer returns a fresh one for the
 * same login session; no Mojang token is involved. {@link SkysensBackend} renews ahead of time ({@link #maintain}); a
 * caller that finds the token at its end renews it in {@link #session}. When the backend refuses (the session is older
 * than its maximum age, 24 h) or doesn't know the endpoint (404, an older backend), or the token has already expired,
 * the handshake runs again.
 * <p>
 * In the dev environment the offline account has no Mojang session, so {@code POST /auth/dev {username}} is used
 * instead of the handshake (only a backend running the {@code local} profile answers it).
 */
public final class BackendAuth {

    /**
     * Shown (BI status, Collections tab) when Mojang refuses the join: the game's own Minecraft session is no longer
     * valid, which only a restart from the launcher fixes. No trailing period: callers append text after it.
     */
    public static final String SESSION_INVALID_MESSAGE = "Your Minecraft session is no longer valid: restart the game "
            + "from your launcher. Your data is kept and uploaded afterwards";
    /** Log in again when the token expires within this time (at most a quarter of its lifetime). */
    private static final long EXPIRY_MARGIN_MS = 60_000L;
    /** A token is renewed once this share of its lifetime has passed. */
    private static final double RENEW_AT_SHARE = 0.75;
    /** No renewal attempt with a token that expires within this time: it could expire on the way. */
    private static final long RENEW_SAFETY_MS = 5_000L;
    /**
     * Used when the token's lifetime can't be read from the token and the backend's {@code expiresAt} is (almost) in
     * the past by the local clock, which means the two clocks disagree: the token is then used for this long, and a
     * 401 logs in again earlier if it has to.
     */
    private static final long UNKNOWN_LIFETIME_MS = 10 * 60_000L;
    /** After Mojang refused a login (not a transient error), no new handshake for this long, whoever asks. */
    private static final long REFUSED_WAIT_MS = 10 * 60_000L;
    /** After a backend answered 404 to a renewal (it is older than this mod), no renewals for this long. */
    private static final long NO_RENEWAL_WAIT_MS = 60 * 60_000L;
    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    /** A backend token and whom and where it is for. */
    public record Session(@NotNull String token, long expiresAt, @NotNull UUID playerUuid, @NotNull String playerName,
                   @NotNull String origin) {
    }

    /** Login failed. {@code transientFailure}: worth retrying with the normal backoff (Mojang or backend down). */
    public static final class LoginException extends Exception {
        private final boolean transientFailure;
        private final boolean minecraftSessionInvalid;

        LoginException(String message, boolean transientFailure) {
            this(message, transientFailure, false);
        }

        private LoginException(String message, boolean transientFailure, boolean minecraftSessionInvalid) {
            super(message);
            this.transientFailure = transientFailure;
            this.minecraftSessionInvalid = minecraftSessionInvalid;
        }

        public boolean isTransient() {
            return transientFailure;
        }

        /**
         * Mojang refused the join because the game's Minecraft session is no longer valid (authlib's
         * {@code InvalidCredentialsException}, e.g. 403 {@code ForbiddenOperationException}): only a game restart
         * from the launcher helps. The message is {@link #SESSION_INVALID_MESSAGE}.
         */
        public boolean isMinecraftSessionInvalid() {
            return minecraftSessionInvalid;
        }
    }

    private final BackendClient client;
    private final List<Consumer<Session>> loginListeners = new CopyOnWriteArrayList<>();
    private volatile @Nullable Session session;
    /**
     * {@code System.nanoTime()} until which {@link #session} is used. The lifetime is measured locally from the
     * login on, so a wrong or changing PC clock can't make a fresh token look expired (a login per upload).
     */
    private volatile long validUntilNanos;
    /** {@code System.nanoTime()} from which {@link #session} is renewed ahead of time; guarded by {@code this}. */
    private long renewAtNanos;
    /** {@code System.nanoTime()} at which {@link #session} expires on the backend; guarded by {@code this}. */
    private long expiresNanos;
    /** {@code System.nanoTime()} before which a refused login is not tried again; guarded by {@code this}. */
    private long refusedUntilNanos;
    private @Nullable LoginException refused;
    /** True while the last login ended with "Mojang refused the join" (session invalid); read by the settings screen. */
    private volatile boolean minecraftSessionInvalid;
    /** Origin whose backend has no {@code /auth/refresh}, and until when that is believed; guarded by {@code this}. */
    private @Nullable String noRenewalOrigin;
    private long noRenewalUntilNanos;

    BackendAuth(@NotNull BackendClient client) {
        this.client = client;
    }

    /**
     * Called after every successful login or renewal, on the logging-in thread while it holds the lock: must return
     * quickly (hand the work to another thread). Lets a feature use the fresh token for one call without logging in
     * itself.
     */
    public void addLoginListener(@NotNull Consumer<Session> listener) {
        loginListeners.add(listener);
    }

    /**
     * Whether the last login attempt was refused by Mojang because the game's session is no longer valid (only a game
     * restart helps). False after a successful login and after transient errors. Never starts a login.
     */
    public boolean isMinecraftSessionInvalid() {
        return minecraftSessionInvalid;
    }

    /** Lifts the wait after a refused login, so the next {@link #session} call asks Mojang again. */
    synchronized void clearRefusal() {
        refused = null;
    }

    /** The current token if it is still valid for this origin and account, otherwise null. */
    public @Nullable Session valid(@NotNull String origin, @NotNull UUID account) {
        final Session current = session;
        if (current == null || !current.origin().equals(origin) || !current.playerUuid().equals(account)
                || System.nanoTime() - validUntilNanos >= 0) {
            return null;
        }
        return current;
    }

    /** Forgets the token (the backend answered 401). Other features log in again the next time they need it. */
    public void invalidate() {
        session = null;
    }

    /** Forgets {@code stale} after a 401, unless another caller already replaced it with a fresh token. */
    public synchronized void invalidate(@NotNull Session stale) {
        if (session == stale) {
            session = null;
        }
    }

    /**
     * The valid token for {@code origin} and the current account. When there is none it renews the last one (no
     * Mojang) or, if that is not possible, logs in (handshake or dev login). Single-flight: a caller that waited for
     * another's login gets that login's token.
     *
     * @throws IOException    the backend could not be reached or answered with an error
     * @throws LoginException Mojang refused the join (also for {@link #REFUSED_WAIT_MS} afterwards, without trying),
     *                        or the token is for another account
     */
    public synchronized @NotNull Session session(@NotNull String origin) throws IOException, LoginException {
        final UUID account = Minecraft.getInstance().getUser().getProfileId();
        final Session current = valid(origin, account);
        if (current != null) {
            return current;
        }
        // before the refused check: a renewal needs no Mojang, so a dead game session doesn't stop it
        final Session renewed = renew(origin, account);
        if (renewed != null) {
            return renewed;
        }
        return login(origin, account);
    }

    /**
     * Keeps the session alive, called by {@link SkysensBackend}'s keeper on its worker: renews the token once
     * {@link #RENEW_AT_SHARE} of its lifetime has passed, and logs in when there is no session (start of the game,
     * after a refused renewal).
     *
     * @return milliseconds until the next renewal is due
     */
    synchronized long maintain(@NotNull String origin) throws IOException, LoginException {
        final UUID account = Minecraft.getInstance().getUser().getProfileId();
        final long now = System.nanoTime();
        if (valid(origin, account) != null && now - renewAtNanos >= 0 && renewalPossible(origin, now)) {
            renew(origin, account); // a refusal drops the session; session() below then logs in
        }
        session(origin);
        // without renewals (older backend) the next step is the login when the token runs out
        final long due = renewalPossible(origin, System.nanoTime()) ? renewAtNanos : validUntilNanos;
        return Math.max(0, TimeUnit.NANOSECONDS.toMillis(due - System.nanoTime()));
    }

    private boolean renewalPossible(String origin, long now) {
        return !(origin.equals(noRenewalOrigin) && now - noRenewalUntilNanos < 0);
    }

    /**
     * Renews the current token for {@code origin} and {@code account} if it hasn't expired yet. Guarded by
     * {@code this}.
     *
     * @return the new session, or null when a login is needed (no token, expired, or the backend refused)
     * @throws IOException the backend could not be reached or answered with a server error / 429: worth trying
     *                     again while the token is valid, without Mojang
     */
    private @Nullable Session renew(String origin, UUID account) throws IOException {
        final Session stale = session;
        final long now = System.nanoTime();
        if (stale == null || !stale.origin().equals(origin) || !stale.playerUuid().equals(account)
                || now - (expiresNanos - TimeUnit.MILLISECONDS.toNanos(RENEW_SAFETY_MS)) >= 0
                || !renewalPossible(origin, now)) {
            return null;
        }
        final TokenResponse token;
        try {
            token = client.refresh(origin, stale.token());
        } catch (BackendHttpException e) {
            if (e.status() == 429 || e.isServerError()) {
                throw e;
            }
            // 401 (expired, session older than the backend allows, other secret), 403, 404 (older backend): log in
            if (e.status() == 404) {
                noRenewalOrigin = origin;
                noRenewalUntilNanos = now + TimeUnit.MILLISECONDS.toNanos(NO_RENEWAL_WAIT_MS);
            }
            LOGGER.info("[SkySens] Backend login renewal refused ({}), logging in again", e.shortText());
            session = null;
            return null;
        }
        final Session fresh;
        try {
            fresh = install(origin, account, token, stale.playerName());
        } catch (LoginException e) {
            session = null;
            return null;
        }
        LOGGER.info("[SkySens] Renewed the backend login for {} on {}", fresh.playerName(), origin);
        notifyListeners(fresh);
        return fresh;
    }

    /** Guarded by {@code this}. */
    private @NotNull Session login(String origin, UUID account) throws IOException, LoginException {
        final LoginException wasRefused = refused;
        if (wasRefused != null && System.nanoTime() - refusedUntilNanos < 0) {
            throw wasRefused;
        }
        try {
            final Session fresh = handshake(origin, account);
            refused = null;
            minecraftSessionInvalid = false;
            LOGGER.info("[SkySens] Logged in to the backend {} as {}", origin, fresh.playerName());
            notifyListeners(fresh);
            return fresh;
        } catch (LoginException e) {
            minecraftSessionInvalid = e.isMinecraftSessionInvalid();
            if (!e.isTransient()) {
                refused = e;
                refusedUntilNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REFUSED_WAIT_MS);
            }
            throw e;
        }
    }

    private void notifyListeners(Session fresh) {
        for (final Consumer<Session> listener : loginListeners) {
            try {
                listener.accept(fresh);
            } catch (RuntimeException e) {
                LOGGER.warn("[SkySens] Login listener failed", e);
            }
        }
    }

    private @NotNull Session handshake(String origin, UUID account) throws IOException, LoginException {
        session = null;
        final Minecraft minecraft = Minecraft.getInstance();
        final User user = minecraft.getUser();
        final String username = user.getName();
        final TokenResponse token;
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            token = client.devLogin(origin, username);
        } else {
            final ChallengeResponse challenge = client.challenge(origin, username);
            if (challenge.challengeId() == null || challenge.nonce() == null) {
                throw new IOException("incomplete challenge response");
            }
            final String serverId = JoinHash.of(origin, challenge.nonce());
            try {
                minecraft.services().sessionService().joinServer(account, user.getAccessToken(), serverId);
            } catch (AuthenticationUnavailableException e) {
                throw new LoginException("Mojang session server unreachable, retrying", true);
            } catch (InvalidCredentialsException e) {
                LOGGER.warn("[SkySens] Mojang refused the backend login, the game's session is no longer valid: {}",
                        e.getMessage());
                throw new LoginException(SESSION_INVALID_MESSAGE, false, true);
            } catch (AuthenticationException e) {
                throw new LoginException("Mojang refused the login: " + e.getMessage(), false);
            }
            token = client.verify(origin, challenge.challengeId());
        }
        return install(origin, account, token, username);
    }

    /** Checks a token answer and makes it the current session. Guarded by {@code this}. */
    private @NotNull Session install(String origin, UUID account, TokenResponse token, String fallbackName)
            throws IOException, LoginException {
        if (token.token() == null || token.playerUuid() == null || token.expiresAt() == null) {
            throw new IOException("incomplete token response");
        }
        final UUID tokenAccount;
        try {
            tokenAccount = UUID.fromString(token.playerUuid());
        } catch (IllegalArgumentException e) {
            throw new IOException("invalid player UUID in token response");
        }
        if (!tokenAccount.equals(account)) {
            throw new LoginException("backend token is for another account", false);
        }
        final Session fresh = new Session(token.token(), token.expiresAt(), tokenAccount,
                token.playerName() == null ? fallbackName : token.playerName(), origin);
        long lifetimeMs = lifetimeMs(token.token());
        if (lifetimeMs <= 0) {
            lifetimeMs = fresh.expiresAt() - System.currentTimeMillis();
        }
        if (lifetimeMs <= EXPIRY_MARGIN_MS) {
            lifetimeMs = UNKNOWN_LIFETIME_MS;
        }
        final long now = System.nanoTime();
        final long margin = Math.min(EXPIRY_MARGIN_MS, lifetimeMs / 4);
        expiresNanos = now + TimeUnit.MILLISECONDS.toNanos(lifetimeMs);
        validUntilNanos = now + TimeUnit.MILLISECONDS.toNanos(lifetimeMs - margin);
        renewAtNanos = now + TimeUnit.MILLISECONDS.toNanos((long) (lifetimeMs * RENEW_AT_SHARE));
        session = fresh;
        return fresh;
    }

    /**
     * The token's lifetime ({@code exp - iat} of the JWT, both by the backend's clock, so a wrong PC clock doesn't
     * matter), or -1 when it can't be read. Only reads the claims; the token is checked by the backend, not here.
     */
    static long lifetimeMs(String token) {
        try {
            final String[] parts = token.split("\\.");
            if (parts.length != 3) {
                return -1;
            }
            final JsonElement payload = JsonParser.parseString(
                    new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
            if (!(payload instanceof JsonObject claims) || !claims.has("iat") || !claims.has("exp")) {
                return -1;
            }
            final long seconds = claims.get("exp").getAsLong() - claims.get("iat").getAsLong();
            return seconds > 0 ? seconds * 1000L : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
