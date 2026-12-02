package de.vantrex.skysens.shared.bi.auth;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Derives the {@code serverId} that the mod passes to Mojang's {@code joinServer} and the backend passes to
 * {@code hasJoined}. Both sides call this class, so they always compute the same value.
 *
 * <p>{@code serverId = lowercase hex SHA-1("skysens-bi-v1|" + normalisedOrigin + "|" + nonce)}. The prefix makes the
 * hash useless for any real Minecraft server, the origin makes it useless for another SkySens backend, and the client
 * never passes a backend-supplied string to Mojang unchanged. See {@code docs/architecture/bi.md#auth}.
 *
 * <p>The prefix {@value #PREFIX} is a persisted name: changing it breaks login between old mods and a new backend.
 */
public final class JoinHash {

    /** Domain separation prefix. Never change it. */
    public static final String PREFIX = "skysens-bi-v1";

    private JoinHash() {
    }

    /**
     * Computes the {@code serverId} for a backend origin and a challenge nonce.
     *
     * @param origin the backend's base URL; normalised with {@link #normaliseOrigin(String)} first
     * @param nonce  the challenge nonce as returned by the backend
     * @return 40 lowercase hex characters
     * @throws IllegalArgumentException if the origin is not an absolute http(s) URL or the nonce is empty
     */
    public static String of(String origin, String nonce) {
        if (nonce == null || nonce.isEmpty()) {
            throw new IllegalArgumentException("nonce must not be empty");
        }
        String input = PREFIX + "|" + normaliseOrigin(origin) + "|" + nonce;
        return HexFormat.of().formatHex(sha1(input.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Normalises a backend URL to its origin: {@code scheme://host[:port]}.
     * <ul>
     *     <li>scheme and host are lowercased; only {@code http} and {@code https} are accepted</li>
     *     <li>path, query and fragment are dropped (so a trailing slash makes no difference)</li>
     *     <li>the port is kept only when it is not the scheme's default (80 for http, 443 for https)</li>
     *     <li>user info is not allowed</li>
     * </ul>
     * Examples: {@code "HTTP://LocalHost:8080/"} becomes {@code "http://localhost:8080"},
     * {@code "https://bi.example.com:443/api"} becomes {@code "https://bi.example.com"}.
     */
    public static String normaliseOrigin(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("origin must not be empty");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("origin is not a valid URL: " + url, e);
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("origin must be an http or https URL: " + url);
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("origin must not contain user info");
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            throw new IllegalArgumentException("origin has no host: " + url);
        }
        host = host.toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        boolean defaultPort = port == -1
                || ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return scheme + "://" + host + (defaultPort ? "" : ":" + port);
    }

    private static byte[] sha1(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(input);
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform is required to provide SHA-1.
            throw new IllegalStateException("SHA-1 not available", e);
        }
    }
}
