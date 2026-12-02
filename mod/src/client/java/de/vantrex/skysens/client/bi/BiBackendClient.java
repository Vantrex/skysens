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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * HTTP calls to the SkySens backend ({@code java.net.http}, Gson for the shared DTOs). Blocking: only ever called on
 * the BI uploader thread. Every call has a connect timeout and a request timeout, so a backend that accepts the
 * connection but never answers can't hang the uploader either.
 */
final class BiBackendClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration UPLOAD_TIMEOUT = Duration.ofSeconds(20);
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

    private <T> T post(String origin, String path, @Nullable String token, String body, Duration timeout,
                       Class<T> type) throws IOException {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(origin + path))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        final HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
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
