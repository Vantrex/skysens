package de.vantrex.skysens.backend.query.domain;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Keyset position of {@code GET /events}: the sort key of the last event of a page. Sent to the client as an opaque
 * base64url string; clients must not parse it.
 */
public record EventCursor(Instant occurredAt, UUID playerUuid, UUID eventId) {

    public String encode() {
        String raw = occurredAt.toEpochMilli() + "|" + playerUuid + "|" + eventId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** Parses a cursor; {@code null}/blank gives {@code null} (first page), a malformed one is a 400. */
    public static EventCursor decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(value.trim()), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length == 3 && EventValidator.isUuid(parts[1]) && EventValidator.isUuid(parts[2])) {
                long millis = Long.parseLong(parts[0]);
                if (Params.isStorableEpochMilli(millis)) {
                    return new EventCursor(Instant.ofEpochMilli(millis), UUID.fromString(parts[1]),
                            UUID.fromString(parts[2]));
                }
            }
        } catch (IllegalArgumentException e) {
            // falls through
        }
        throw ApiException.invalid("cursor is not valid");
    }
}
