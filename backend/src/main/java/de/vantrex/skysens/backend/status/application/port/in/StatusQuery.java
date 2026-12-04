package de.vantrex.skysens.backend.status.application.port.in;

/** Whether the backend is up, its database answers and the Hypixel API is usable ({@code GET /api/status}). */
public interface StatusQuery {

    boolean databaseUp();

    /** Whether the backend can use the Hypixel API now: {@code ok}, {@code disabled}, {@code key_invalid}, ... */
    String hypixelApi();
}
