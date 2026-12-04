package de.vantrex.skysens.backend.common.error;

import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;

/**
 * An expected error that becomes an {@link de.vantrex.skysens.shared.bi.api.ApiError} response. Framework-free, so
 * domain and application code can throw it; {@code common/web/ApiExceptionHandler} turns it into the HTTP answer.
 * The message is sent to the client, so it must never contain secrets or tokens.
 */
public class ApiException extends RuntimeException {

    /** The HTTP status an error is answered with. */
    public enum Status {
        BAD_REQUEST(400),
        UNAUTHORIZED(401),
        FORBIDDEN(403),
        NOT_FOUND(404),
        CONTENT_TOO_LARGE(413),
        TOO_MANY_REQUESTS(429),
        BAD_GATEWAY(502),
        SERVICE_UNAVAILABLE(503);

        private final int code;

        Status(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    private final Status status;
    private final String code;
    private final long retryAfterSeconds;

    public ApiException(Status status, String code, String message) {
        this(status, code, message, 0);
    }

    public ApiException(Status status, String code, String message, long retryAfterSeconds) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** 400 {@code invalid_request}. */
    public static ApiException invalid(String message) {
        return new ApiException(Status.BAD_REQUEST, ApiErrorCodes.INVALID_REQUEST, message);
    }

    public Status status() {
        return status;
    }

    public String code() {
        return code;
    }

    /** Seconds for the {@code Retry-After} header, or 0 for none. */
    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
