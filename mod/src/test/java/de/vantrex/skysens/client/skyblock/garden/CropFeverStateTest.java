package de.vantrex.skysens.client.skyblock.garden;

import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.CropFeverChangeEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lines from the user's logs (26.1.2 profile, 2026-06-28, 20:02:59 to 20:04:01). */
class CropFeverStateTest {

    private final List<CropFeverChangeEvent> events = new ArrayList<>();

    private CropFeverState state() {
        EventListenerRegistry.REGISTRY.registerListener(this.events::add, CropFeverChangeEvent.class);
        return new CropFeverState();
    }

    @Test
    void startAndEnd() {
        final CropFeverState state = state();
        state.onLine("WOAH! You caught a case of the CROP FEVER for 60 seconds!", 1_000);
        assertTrue(state.isFeverActive());
        state.onLine("GONE! Your CROP FEVER has been cured!", 63_000);
        assertFalse(state.isFeverActive());
        assertEquals(2, this.events.size());
        assertTrue(this.events.get(0).isActive());
        final CropFeverChangeEvent end = this.events.get(1);
        assertFalse(end.isActive());
        assertTrue(end.isComplete());
        assertEquals(62_000, end.durationMs());
    }

    @Test
    void secondStartEndsTheFirstAsIncomplete() {
        final CropFeverState state = state();
        state.onLine("WOAH! You caught a case of the CROP FEVER for 60 seconds!", 0);
        state.onLine("WOAH! You caught a case of the CROP FEVER for 60 seconds!", 100_000);
        assertEquals(3, this.events.size());
        assertFalse(this.events.get(1).isComplete());
        assertTrue(state.isFeverActive());
    }

    @Test
    void endWithoutStartAndOtherLinesAreIgnored() {
        final CropFeverState state = state();
        state.onLine("GONE! Your CROP FEVER has been cured!", 0);
        state.onLine("RARE CROP! Squash (+110☀)", 0);
        assertFalse(state.isFeverActive());
        assertTrue(this.events.isEmpty());
    }

}
