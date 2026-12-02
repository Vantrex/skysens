package de.vantrex.skysens.client.bi;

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

import java.io.IOException;
import java.util.UUID;

/**
 * Logs in to the SkySens backend with Mojang's session handshake and keeps the backend token <b>in memory only</b>.
 * See {@code docs/architecture/bi.md#auth}. Only called on the BI uploader thread (it blocks on network).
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
final class BiAuthService {

    /** Log in again when the token expires within this time. */
    private static final long EXPIRY_MARGIN_MS = 60_000L;
    /**
     * Used when the backend's {@code expiresAt} is (almost) in the past by the local clock, which means the two
     * clocks disagree: the token is then used for this long, and a 401 logs in again earlier if it has to.
     */
    private static final long UNKNOWN_LIFETIME_MS = 10 * 60_000L;

    /** A backend token and whom and where it is for. */
    record Session(@NotNull String token, long expiresAt, @NotNull UUID playerUuid, @NotNull String playerName,
                   @NotNull String origin) {
    }

    /** Login failed. {@code transientFailure}: worth retrying with the normal backoff (Mojang or backend down). */
    static final class LoginException extends Exception {
        private final boolean transientFailure;

        LoginException(String message, boolean transientFailure) {
            super(message);
            this.transientFailure = transientFailure;
        }

        boolean isTransient() {
            return transientFailure;
        }
    }

    private final BiBackendClient client;
    private volatile @Nullable Session session;
    /**
     * {@code System.nanoTime()} until which {@link #session} is used. The lifetime is measured locally from the
     * login on, so a wrong or changing PC clock can't make a fresh token look expired (a login per upload).
     */
    private volatile long validUntilNanos;

    BiAuthService(@NotNull BiBackendClient client) {
        this.client = client;
    }

    /** The current token if it is still valid for this origin and account, otherwise null. */
    @Nullable Session valid(@NotNull String origin, @NotNull UUID account) {
        final Session current = session;
        if (current == null || !current.origin().equals(origin) || !current.playerUuid().equals(account)
                || System.nanoTime() - validUntilNanos >= 0) {
            return null;
        }
        return current;
    }

    /** Forgets the token (401, URL changed, BI turned off). */
    void invalidate() {
        session = null;
    }

    boolean isLoggedIn() {
        return session != null;
    }

    /**
     * Runs the handshake (or the dev login) against {@code origin}.
     *
     * @throws IOException    the backend could not be reached or answered with an error
     * @throws LoginException Mojang refused the join, or the token is for another account
     */
    @NotNull Session login(@NotNull String origin) throws IOException, LoginException {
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
        validUntilNanos = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(lifetimeMs);
        session = fresh;
        return fresh;
    }
}
