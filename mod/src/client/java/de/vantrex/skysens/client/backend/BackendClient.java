package de.vantrex.skysens.client.backend;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.vantrex.skysens.shared.bi.api.ApiError;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.ChallengeRequest;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.PriceFeedHeaders;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.api.VerifyRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import net.fabricmc.loader.api.FabricLoader;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPInputStream;

/**
 * HTTP calls to the SkySens backend ({@code java.net.http}, Gson for the shared DTOs), used by every feature that talks
 * to it (BI, shared player scale). Blocking: only ever called on worker threads (BI uploader, dashboard queries,
 * {@link SkysensBackend#executor()}), never on the client thread. Every call has a connect timeout, a request timeout
 * (until the response headers) and a deadline for the whole exchange, so a backend that accepts the connection but
 * never answers, or stops in the middle of the response body, can't hang a worker either.
 */
public final class BackendClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration UPLOAD_TIMEOUT = Duration.ofSeconds(20);
    /** Dashboard reads, co-op share updates, the delete request and the other small calls. */
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(10);
    /** Time for the response body on top of the request timeout, which only runs until the headers arrived. */
    private static final Duration BODY_TIMEOUT = Duration.ofSeconds(10);
    private static final Gson GSON = new Gson();

    private static final String MOD_VERSION = FabricLoader.getInstance().getModContainer("skysens")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public ChallengeResponse challenge(@NotNull String origin, @NotNull String username) throws IOException {
        return post(origin, ApiPaths.AUTH_CHALLENGE, null, GSON.toJson(new ChallengeRequest(username)), AUTH_TIMEOUT,
                ChallengeResponse.class);
    }

    public TokenResponse verify(@NotNull String origin, @NotNull String challengeId) throws IOException {
        return post(origin, ApiPaths.AUTH_VERIFY, null, GSON.toJson(new VerifyRequest(challengeId)), AUTH_TIMEOUT,
                TokenResponse.class);
    }

    /** Dev login of the backend's {@code local} profile, for the offline dev client only. */
    public TokenResponse devLogin(@NotNull String origin, @NotNull String username) throws IOException {
        return post(origin, ApiPaths.AUTH_DEV, null, GSON.toJson(new ChallengeRequest(username)), AUTH_TIMEOUT,
                TokenResponse.class);
    }

    /**
     * Renews a still valid backend token without Mojang ({@code POST /auth/refresh}, no body). Only the backend's own
     * token is sent. A backend without the endpoint answers 404 (or 401 for an expired token).
     */
    public TokenResponse refresh(@NotNull String origin, @NotNull String token) throws IOException {
        return send(origin, ApiPaths.AUTH_REFRESH, token, "POST", null, AUTH_TIMEOUT, TokenResponse.class);
    }

    /** Sends one batch. {@code batchJson} is an {@code EventBatch} already serialised. */
    public IngestResult postEvents(@NotNull String origin, @NotNull String token, @NotNull String batchJson) throws IOException {
        return post(origin, ApiPaths.EVENTS, token, batchJson, UPLOAD_TIMEOUT, IngestResult.class);
    }

    /** {@code GET path?query}, parsed as {@code type} (a class, or a {@code TypeToken} type for lists). */
    public <T> T get(@NotNull String origin, @NotNull String pathAndQuery, @NotNull String token, @NotNull Type type)
            throws IOException {
        return send(origin, pathAndQuery, token, "GET", null, QUERY_TIMEOUT, type);
    }

    /** {@code PUT path} with a JSON body, parsed as {@code type}. */
    public <T> T put(@NotNull String origin, @NotNull String path, @NotNull String token, @NotNull String bodyJson,
              @NotNull Type type) throws IOException {
        return send(origin, path, token, "PUT", bodyJson, QUERY_TIMEOUT, type);
    }

    /** {@code DELETE path?query}, parsed as {@code type}. */
    public <T> T delete(@NotNull String origin, @NotNull String pathAndQuery, @NotNull String token, @NotNull Type type)
            throws IOException {
        return send(origin, pathAndQuery, token, "DELETE", null, QUERY_TIMEOUT, type);
    }

    /** {@code PUT path} with a JSON body, for an endpoint that answers 204 without a body. */
    public void putNoContent(@NotNull String origin, @NotNull String path, @NotNull String token,
                             @NotNull String bodyJson) throws IOException {
        exchange(origin, path, token, "PUT", bodyJson, QUERY_TIMEOUT, null);
    }

    /** {@code DELETE path}, for an endpoint that answers 204 without a body. */
    public void deleteNoContent(@NotNull String origin, @NotNull String path, @NotNull String token)
            throws IOException {
        exchange(origin, path, token, "DELETE", null, QUERY_TIMEOUT, null);
    }

    /** Answer of {@link #getPublic}: {@code body} is null when the backend answered 304 (unchanged). */
    public record PublicResponse<T>(@Nullable T body, @Nullable String etag) {
    }

    /**
     * {@code GET path} of a public endpoint (no token) with {@code If-None-Match} when {@code etag} is known. A 304
     * gives a {@link PublicResponse} without body.
     */
    public <T> PublicResponse<T> getPublic(@NotNull String origin, @NotNull String path, @Nullable String etag,
                                           @NotNull Type type) throws IOException {
        final HttpResponse<String> response = exchange(origin, path, null, "GET", null, QUERY_TIMEOUT, etag);
        final String newEtag = response.headers().firstValue("ETag").orElse(etag);
        if (response.statusCode() == 304) {
            return new PublicResponse<>(null, newEtag);
        }
        return new PublicResponse<>(parse(response, path, type), newEtag);
    }

    private <T> T post(String origin, String path, @Nullable String token, String body, Duration timeout,
                       Type type) throws IOException {
        return send(origin, path, token, "POST", body, timeout, type);
    }

    private <T> T send(String origin, String path, @Nullable String token, String method, @Nullable String body,
                       Duration timeout, Type type) throws IOException {
        return parse(exchange(origin, path, token, method, body, timeout, null), path, type);
    }

    /**
     * Answer of {@link #getFeed}: {@code body} (unzipped) is null when the backend answered 304 (unchanged).
     *
     * @param fetchedAt the backend's {@code X-SkySens-Fetched-At}, or null
     */
    public record FeedResponse(byte @Nullable [] body, @Nullable String etag, @Nullable Long fetchedAt) {
    }

    /**
     * {@code GET path} of an authenticated feed ({@code /prices/market}, {@code /prices/catalog}) with
     * {@code If-None-Match} when {@code etag} is known, asking for gzip. The body is unzipped if it came zipped.
     */
    public FeedResponse getFeed(@NotNull String origin, @NotNull String path, @NotNull String token,
                                @Nullable String etag) throws IOException {
        final HttpResponse<byte[]> response = exchange(origin, path, token, "GET", null, QUERY_TIMEOUT, etag,
                HttpResponse.BodyHandlers.ofByteArray(), true);
        final String newEtag = response.headers().firstValue("ETag").orElse(etag);
        Long fetchedAt = null;
        try {
            final String header = response.headers().firstValue(PriceFeedHeaders.FETCHED_AT).orElse(null);
            fetchedAt = header == null ? null : Long.parseLong(header.trim());
        } catch (NumberFormatException ignored) {
            // display only
        }
        if (response.statusCode() == 304) {
            return new FeedResponse(null, newEtag, fetchedAt);
        }
        byte[] body = response.body();
        if (response.headers().firstValue("Content-Encoding").map(v -> v.trim().equalsIgnoreCase("gzip")).orElse(false)) {
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                body = in.readAllBytes();
            }
        }
        return new FeedResponse(body, newEtag, fetchedAt);
    }

    /** Runs the request; a status other than 2xx or 304 becomes a {@link BackendHttpException}. */
    private HttpResponse<String> exchange(String origin, String path, @Nullable String token, String method,
                                          @Nullable String body, Duration timeout, @Nullable String ifNoneMatch)
            throws IOException {
        return exchange(origin, path, token, method, body, timeout, ifNoneMatch,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), false);
    }

    private <B> HttpResponse<B> exchange(String origin, String path, @Nullable String token, String method,
                                         @Nullable String body, Duration timeout, @Nullable String ifNoneMatch,
                                         HttpResponse.BodyHandler<B> handler, boolean acceptGzip)
            throws IOException {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(origin + path))
                .timeout(timeout)
                .header("Accept", "application/json")
                .header(ApiPaths.VERSION_HEADER, MOD_VERSION);
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (ifNoneMatch != null) {
            request.header("If-None-Match", ifNoneMatch);
        }
        if (acceptGzip) {
            request.header("Accept-Encoding", "gzip");
        }
        final HttpResponse<B> response;
        final CompletableFuture<HttpResponse<B>> exchange = http.sendAsync(request.build(), handler);
        try {
            response = exchange.get(timeout.plus(BODY_TIMEOUT).toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            exchange.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } catch (TimeoutException e) {
            exchange.cancel(true);
            throw new HttpTimeoutException("response timed out");
        } catch (ExecutionException e) {
            // keep the original type (ConnectException, HttpTimeoutException, ...): the status line tells them apart
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException(String.valueOf(e.getCause()), e.getCause());
        }
        final int status = response.statusCode();
        if (status / 100 != 2 && !(status == 304 && ifNoneMatch != null)) {
            throw error(response.statusCode(), response.headers(), errorBody(response.body()));
        }
        return response;
    }

    /** An error body as text (JSON {@code ApiError} or a proxy page); gzip bodies are not decoded. */
    private static String errorBody(@Nullable Object body) {
        if (body instanceof String text) {
            return text;
        }
        if (body instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return "";
    }

    private static <T> T parse(HttpResponse<String> response, String path, Type type) throws IOException {
        try {
            final T parsed = GSON.fromJson(response.body(), type);
            if (parsed == null) {
                throw new IOException("empty response from " + path);
            }
            return parsed;
        } catch (JsonParseException e) {
            throw new IOException("unexpected response from " + path, e);
        }
    }

    private static BackendHttpException error(int status, HttpHeaders headers, String body) {
        String code = null;
        String message = null;
        try {
            final ApiError error = GSON.fromJson(body, ApiError.class);
            if (error != null) {
                code = error.code();
                message = error.message();
            }
        } catch (JsonParseException ignored) {
            // not an ApiError body (proxy error page, ...)
        }
        long retryAfterMs = -1;
        final String retryAfter = headers.firstValue("Retry-After").orElse(null);
        if (retryAfter != null) {
            try {
                retryAfterMs = Math.max(0, Long.parseLong(retryAfter.trim())) * 1000L;
            } catch (NumberFormatException ignored) {
                // HTTP-date form: use the normal backoff
            }
        }
        return new BackendHttpException(status, code, message, retryAfterMs);
    }
}
