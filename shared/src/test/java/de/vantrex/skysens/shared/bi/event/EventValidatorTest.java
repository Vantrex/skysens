package de.vantrex.skysens.shared.bi.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.vantrex.skysens.shared.bi.api.EventDto;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EventValidatorTest {

    private static final String ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String SESSION = "7c9e6679-7425-40de-944b-e07fc1f90ae7";

    private static EventDto delta() {
        return new EventDto(ID, EventTypes.DROP_ITEM, "DELTA", 1_700_000_000_000L, null, null, SESSION,
                "dynamic", "Your Island", "ENCHANTED_DIAMOND", 2.0, 3200.0, EventSources.SKYSENS,
                Map.of(AttributeKeys.RARITY, "RARE"));
    }

    private static EventDto with(String kind, Long durationMs) {
        EventDto e = delta();
        return new EventDto(e.eventId(), e.type(), kind, e.occurredAt(), durationMs, e.profileId(), e.sessionId(),
                e.island(), e.zone(), e.key(), e.amount(), e.coins(), e.source(), e.attributes());
    }

    private static Optional<String> reason(EventDto e) {
        return EventValidator.validate(e);
    }

    @Test
    void validEventsPass() {
        assertEquals(Optional.empty(), reason(delta()));
        assertEquals(Optional.empty(), reason(with("SPAN", 0L)));
        assertEquals(Optional.empty(), reason(with("MARK", null)));
        EventDto minimal = new EventDto(ID.toUpperCase(), "future.v9.thing", "SNAPSHOT", 1L, null, null, SESSION,
                null, null, null, null, null, "import", null);
        assertEquals(Optional.empty(), reason(minimal));
    }

    @Test
    void rejectsBadFields() {
        EventDto e = delta();
        assertEquals(Optional.of(RejectReasons.MISSING_EVENT), reason(null));
        assertEquals(Optional.of(RejectReasons.INVALID_EVENT_ID), reason(new EventDto("1-1-1-1-1", e.type(), e.kind(),
                e.occurredAt(), null, null, SESSION, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_TYPE), reason(new EventDto(ID, "Drop.Item", e.kind(),
                e.occurredAt(), null, null, SESSION, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_TYPE), reason(new EventDto(ID, "a".repeat(65), e.kind(),
                e.occurredAt(), null, null, SESSION, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_KIND), reason(with("delta", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_KIND), reason(with(null, null)));
        assertEquals(Optional.of(RejectReasons.INVALID_DURATION), reason(with("SPAN", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_DURATION), reason(with("SPAN", -1L)));
        assertEquals(Optional.of(RejectReasons.INVALID_DURATION), reason(with("DELTA", 5L)));
        assertEquals(Optional.of(RejectReasons.INVALID_OCCURRED_AT), reason(new EventDto(ID, e.type(), e.kind(),
                0L, null, null, SESSION, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_PROFILE_ID), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, "nope", SESSION, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_SESSION_ID), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, null, null, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_LOCATION), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, SESSION, "x".repeat(65), null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_KEY), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, SESSION, null, null, "x".repeat(129), null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_NUMBER), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, SESSION, null, null, null, Double.NaN, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_NUMBER), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, SESSION, null, null, null, null, Double.POSITIVE_INFINITY, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_SOURCE), reason(new EventDto(ID, e.type(), e.kind(),
                1L, null, null, SESSION, null, null, null, null, null, " ", null)));
    }

    @Test
    void rejectsNulCharacters() {
        String nul = "A\0B";
        assertEquals(Optional.of(RejectReasons.INVALID_LOCATION), reason(new EventDto(ID, "drop.item", "DELTA",
                1L, null, null, SESSION, nul, null, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_LOCATION), reason(new EventDto(ID, "drop.item", "DELTA",
                1L, null, null, SESSION, null, nul, null, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_KEY), reason(new EventDto(ID, "drop.item", "DELTA",
                1L, null, null, SESSION, null, null, nul, null, null, "skysens", null)));
        assertEquals(Optional.of(RejectReasons.INVALID_SOURCE), reason(new EventDto(ID, "drop.item", "DELTA",
                1L, null, null, SESSION, null, null, null, null, null, nul, null)));
        for (Map<String, String> attributes : List.of(Map.of(nul, "v"), Map.of("k", nul))) {
            assertEquals(Optional.of(RejectReasons.INVALID_ATTRIBUTES), reason(new EventDto(ID, "drop.item", "DELTA",
                    1L, null, null, SESSION, null, null, null, null, null, "skysens", attributes)));
        }
    }

    @Test
    void attributeLimits() {
        Map<String, String> many = new HashMap<>();
        for (int i = 0; i < EventLimits.MAX_ATTRIBUTES + 1; i++) {
            many.put("k" + i, "v");
        }
        Map<String, String> nullValue = new HashMap<>();
        nullValue.put("k", null);
        for (Map<String, String> attributes : List.of(many, nullValue, Map.of("", "v"),
                Map.of("k".repeat(65), "v"), Map.of("k", "v".repeat(257)))) {
            EventDto e = new EventDto(ID, "drop.item", "DELTA", 1L, null, null, SESSION, null, null, null, null,
                    null, "skysens", attributes);
            assertEquals(Optional.of(RejectReasons.INVALID_ATTRIBUTES), reason(e), attributes.toString());
        }
    }

    @Test
    void uuidAndTypeHelpers() {
        assertTrue(EventValidator.isUuid(ID));
        assertFalse(EventValidator.isUuid("1-1-1-1-1"));
        assertFalse(EventValidator.isUuid(ID.replace("-", "")));
        assertTrue(EventValidator.isValidType("bazaar.order.filled"));
        assertFalse(EventValidator.isValidType(""));
        assertFalse(EventValidator.isValidType("drop item"));
    }
}
