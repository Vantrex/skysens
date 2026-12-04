package de.vantrex.skysens.client.backend;

import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The mod's login to the SkySens backend, shared by every feature that needs one (BI, shared player scale): Mojang's
 * session handshake, the backend token kept <b>in memory only</b>. See {@code docs/architecture/bi.md#auth}. Blocks on
 * network, so it is only called on worker threads. Thread-safe: {@link #session} is single-flight, concurrent callers
 * share one handshake.
 * <ol>
 *     <li>{@code POST /auth/challenge {username}}: first, so a backend that is down never costs a Mojang call.</li>
 *     <li>{@code serverId = JoinHash.of(backendOrigin, nonce)}: derived by the client, a backend string is never
 *     passed to Mojang unchanged.</li>
 *     <li>{@code Minecraft.services().sessionService().joinServer(profileId, accessToken, serverId)}: authlib's
 *     {@code MinecraftSessionService}, the call vanilla makes when joining a server
 *     ({@code ClientHandshakePacketListenerImpl.authenticateServer}). The access token goes to Mojang only.</li>
 *     <li>{@code POST /auth/verify {challengeId}} returns the backend token.</li>
 * </ol>
 * In the dev environment the offline account has no Mojang session, so {@code POST /auth/dev {username}} is used
 * instead (only a backend running the {@code local} profile answers it).
 */
public final class BackendAuth {

    /** Log in again when the token expires within this time. */
    private static final long EXPIRY_MARGIN_MS = 60_000L;
    /**
     * Used when the backend's {@code expiresAt} is (almost) in the past by the local clock, which means the two
     * clocks disagree: the token is then used for this long, and a 401 logs in again earlier if it has to.
     */
    private static final long UNKNOWN_LIFETIME_MS = 10 * 60_000L;
    /** After Mojang refused a login (not a transient error), no new handshake for this long, whoever asks. */
    private static final long REFUSED_WAIT_MS = 10 * 60_000L;
    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    /** A backend token and whom and where it is for. */
    public record Session(@NotNull String token, long expiresAt, @NotNull UUID playerUuid, @NotNull String playerName,
                   @NotNull String origin) {
    }

    /** Login failed. {@code transientFailure}: worth retrying with the normal backoff (Mojang or backend down). */
    public static final class LoginException extends Exception {
        private final boolean transientFailure;

        LoginException(String message, boolean transientFailure) {
            super(message);
            this.transientFailure = transientFailure;
        }

        public boolean isTransient() {
            return transientFailure;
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
    /** {@code System.nanoTime()} before which a refused login is not tried again; guarded by {@code this}. */
    private long refusedUntilNanos;
    private @Nullable String refusedMessage;

    BackendAuth(@NotNull BackendClient client) {
        this.client = client;
    }

    /**
     * Called after every successful login, on the logging-in thread while it holds the lock: must return quickly (hand
     * the work to another thread). Lets a feature use the fresh token for one call without logging in itself.
     */
    public void addLoginListener(@NotNull Consumer<Session> listener) {
        loginListeners.add(listener);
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
     * The valid token for {@code origin} and the current account, logging in (handshake or dev login) when there is
     * none. Single-flight: a caller that waited for another's login gets that login's token.
     *
     * @throws IOException    the backend could not be reached or answered with an error
     * @throws LoginException Mojang refused the join (also for {@link #REFUSED_WAIT_MS} afterwards, without trying),
     *                        or the token is for another account
     */
    public synchronized @NotNull Session session(@NotNull String origin) throws IOException, LoginException {
        final Session current = valid(origin, Minecraft.getInstance().getUser().getProfileId());
        if (current != null) {
            return current;
        }
        if (refusedMessage != null && System.nanoTime() - refusedUntilNanos < 0) {
            throw new LoginException(refusedMessage, false);
        }
        try {
            final Session fresh = login(origin);
            refusedMessage = null;
            LOGGER.info("[SkySens] Logged in to the backend {} as {}", origin, fresh.playerName());
            for (final Consumer<Session> listener : loginListeners) {
                try {
                    listener.accept(fresh);
                } catch (RuntimeException e) {
                    LOGGER.warn("[SkySens] Login listener failed", e);
                }
            }
            return fresh;
        } catch (LoginException e) {
            if (!e.isTransient()) {
                refusedMessage = e.getMessage();
                refusedUntilNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REFUSED_WAIT_MS);
            }
            throw e;
        }
    }

    private @NotNull Session login(@NotNull String origin) throws IOException, LoginException {
        session = null;
        final Minecraft minecraft = Minecraft.getInstance();
        final User user = minecraft.getUser();
        final String username = user.getName();
        final UUID account = user.getProfileId();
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
                throw new LoginException("Mojang session server unreachable", true);
            } catch (AuthenticationException e) {
                throw new LoginException("Mojang refused the login: " + e.getMessage(), false);
            }
            token = client.verify(origin, challenge.challengeId());
        }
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
                token.playerName() == null ? username : token.playerName(), origin);
        long lifetimeMs = fresh.expiresAt() - System.currentTimeMillis() - EXPIRY_MARGIN_MS;
        if (lifetimeMs <= 0) {
            lifetimeMs = UNKNOWN_LIFETIME_MS;
        }
        validUntilNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(lifetimeMs);
        session = fresh;
        return fresh;
    }
}
