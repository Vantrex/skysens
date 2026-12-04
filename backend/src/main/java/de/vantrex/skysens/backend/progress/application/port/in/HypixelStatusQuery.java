package de.vantrex.skysens.backend.progress.application.port.in;

import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;

/** Whether the backend can use the Hypixel API now ({@code GET /api/status}). */
public interface HypixelStatusQuery {

    HypixelAvailability hypixelAvailability();
}
