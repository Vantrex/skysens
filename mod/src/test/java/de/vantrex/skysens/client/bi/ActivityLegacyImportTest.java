package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivityLegacyImportTest {

    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void entryBecomesSpanWithRealTimesAndDeterministicId() {
        EventDto a = ActivityLegacyImport.toEvent(PLAYER, "DUNGEON", "F7", 1_000_000L, 1_300_000L, 3);
        EventDto b = ActivityLegacyImport.toEvent(PLAYER, "DUNGEON", "F7", 1_000_000L, 1_300_000L, 3);
        assertEquals(a.eventId(), b.eventId());
        assertEquals("activity.span", a.type());
        assertEquals("SPAN", a.kind());
        assertEquals(1_300_000L, a.occurredAt());
        assertEquals(300_000L, a.durationMs());
        assertEquals("DUNGEON", a.key());
        assertEquals(3.0, a.amount());
        assertEquals("import", a.source());
        assertEquals("F7", a.attributes().get("label"));
        assertEquals(BiMigration.importSessionId(PLAYER).toString(), a.sessionId());
        assertTrue(EventValidator.validate(a).isEmpty(), () -> String.valueOf(EventValidator.validate(a)));
        assertNotEquals(a.eventId(), ActivityLegacyImport.toEvent(PLAYER, "DUNGEON", "F6", 1_000_000L, 1_300_000L, 3).eventId());
    }
}
