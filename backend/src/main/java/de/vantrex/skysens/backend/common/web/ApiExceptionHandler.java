package de.vantrex.skysens.backend.common.web;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiError;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns every error into the one error body of the API, {@code { code, message }}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException e) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(e.status().code());
        if (e.retryAfterSeconds() > 0) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfterSeconds()));
        }
        return response.body(new ApiError(e.code(), e.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest()
                .body(new ApiError(ApiErrorCodes.INVALID_REQUEST, "Request body is missing or not valid JSON"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception e) {
        if (e instanceof ErrorResponse errorResponse) {
            // Spring MVC's own errors (no handler, wrong method, wrong media type, ...).
            HttpStatusCode status = errorResponse.getStatusCode();
            String code = status.value() == 404 ? ApiErrorCodes.NOT_FOUND
                    : status.is4xxClientError() ? ApiErrorCodes.INVALID_REQUEST
                    : ApiErrorCodes.INTERNAL;
            String message = status.value() == 404 ? "Not found" : "Request not supported";
            return ResponseEntity.status(status).body(new ApiError(code, message));
        }
        LOG.error("Unhandled error", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError(ApiErrorCodes.INTERNAL, "Internal server error"));
    }
}
