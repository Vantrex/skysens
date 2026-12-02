package de.vantrex.skysens.client.bi;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.vantrex.skysens.shared.bi.api.ApiError;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.ChallengeRequest;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.api.VerifyRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * HTTP calls to the SkySens backend ({@code java.net.http}, Gson for the shared DTOs). Blocking: only ever called on
 * the BI uploader thread and the dashboard's query thread ({@link BiQueryService}), never on the client thread. Every call has a connect timeout, a request timeout (until the response headers) and a
 * deadline for the whole exchange, so a backend that accepts the connection but never answers, or stops in the middle
 * of the response body, can't hang the uploader either.
 */
final class BiBackendClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration UPLOAD_TIMEOUT = Duration.ofSeconds(20);
    /** Dashboard reads, co-op share updates and the delete request. */
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(10);
    /** Time for the response body on top of the request timeout, which only runs until the headers arrived. */
    private static final Duration BODY_TIMEOUT = Duration.ofSeconds(10);
    private static final Gson GSON = new Gson();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    ChallengeResponse challenge(@NotNull String origin, @NotNull String username) throws IOException {
        return post(origin, ApiPaths.AUTH_CHALLENGE, null, GSON.toJson(new ChallengeRequest(username)), AUTH_TIMEOUT,
                ChallengeResponse.class);
    }

    TokenResponse verify(@NotNull String origin, @NotNull String challengeId) throws IOException {
        return post(origin, ApiPaths.AUTH_VERIFY, null, GSON.toJson(new VerifyRequest(challengeId)), AUTH_TIMEOUT,
                TokenResponse.class);
    }

    /** Dev login of the backend's {@code local} profile, for the offline dev client only. */
    TokenResponse devLogin(@NotNull String origin, @NotNull String username) throws IOException {
        return post(origin, ApiPaths.AUTH_DEV, null, GSON.toJson(new ChallengeRequest(username)), AUTH_TIMEOUT,
                TokenResponse.class);
    }

    /** Sends one batch. {@code batchJson} is an {@code EventBatch} already serialised. */
    IngestResult postEvents(@NotNull String origin, @NotNull String token, @NotNull String batchJson) throws IOException {
        return post(origin, ApiPaths.EVENTS, token, batchJson, UPLOAD_TIMEOUT, IngestResult.class);
    }

    /** {@code GET path?query}, parsed as {@code type} (a class, or a {@code TypeToken} type for lists). */
    <T> T get(@NotNull String origin, @NotNull String pathAndQuery, @NotNull String token, @NotNull Type type)
            throws IOException {
        return send(origin, pathAndQuery, token, "GET", null, QUERY_TIMEOUT, type);
    }

    /** {@code PUT path} with a JSON body, parsed as {@code type}. */
    <T> T put(@NotNull String origin, @NotNull String path, @NotNull String token, @NotNull String bodyJson,
              @NotNull Type type) throws IOException {
        return send(origin, path, token, "PUT", bodyJson, QUERY_TIMEOUT, type);
    }

    /** {@code DELETE path?query}, parsed as {@code type}. */
    <T> T delete(@NotNull String origin, @NotNull String pathAndQuery, @NotNull String token, @NotNull Type type)
            throws IOException {
        return send(origin, pathAndQuery, token, "DELETE", null, QUERY_TIMEOUT, type);
    }

    private <T> T post(String origin, String path, @Nullable String token, String body, Duration timeout,
                       Type type) throws IOException {
        return send(origin, path, token, "POST", body, timeout, type);
    }

    private <T> T send(String origin, String path, @Nullable String token, String method, @Nullable String body,
                       Duration timeout, Type type) throws IOException {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(origin + path))
                .timeout(timeout)
                .header("Accept", "application/json");
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        final HttpResponse<String> response;
        final CompletableFuture<HttpResponse<String>> exchange =
                http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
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
        if (status / 100 != 2) {
            throw error(response);
        }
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

    private static BiHttpException error(HttpResponse<String> response) {
        String code = null;
        String message = null;
        try {
            final ApiError error = GSON.fromJson(response.body(), ApiError.class);
            if (error != null) {
                code = error.code();
                message = error.message();
            }
        } catch (JsonParseException ignored) {
            // not an ApiError body (proxy error page, ...)
        }
        long retryAfterMs = -1;
        final String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
        if (retryAfter != null) {
            try {
                retryAfterMs = Math.max(0, Long.parseLong(retryAfter.trim())) * 1000L;
            } catch (NumberFormatException ignored) {
                // HTTP-date form: use the normal backoff
            }
        }
        return new BiHttpException(response.statusCode(), code, message, retryAfterMs);
    }
}
