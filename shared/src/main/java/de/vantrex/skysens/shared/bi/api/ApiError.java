package de.vantrex.skysens.shared.bi.api;

/**
 * Body of every error response of the BI API.
 *
 * @param code    stable machine-readable code, one of {@link ApiErrorCodes}
 * @param message human-readable description, for logs only
 */
public record ApiError(String code, String message) {
}
