package de.vantrex.skysens.client.bi;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/** The backend answered with an HTTP error. {@code code} is the {@code ApiError.code} if the body had one. */
final class BiHttpException extends IOException {

    private final int status;
    private final @Nullable String code;
    /** From {@code Retry-After}, in milliseconds, or -1. */
    private final long retryAfterMs;

    BiHttpException(int status, @Nullable String code, @Nullable String message, long retryAfterMs) {
        super("HTTP " + status + (code == null ? "" : " " + code) + (message == null ? "" : ": " + message));
        this.status = status;
        this.code = code;
        this.retryAfterMs = retryAfterMs;
    }

    int status() {
        return status;
    }

    @Nullable String code() {
        return code;
    }

    long retryAfterMs() {
        return retryAfterMs;
    }

    boolean isServerError() {
        return status >= 500;
    }

    /** Short text for the status line. */
    String shortText() {
        return "HTTP " + status + (code == null ? "" : " (" + code + ")");
    }
}
