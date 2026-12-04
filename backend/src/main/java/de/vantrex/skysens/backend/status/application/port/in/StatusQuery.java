package de.vantrex.skysens.backend.status.application.port.in;

/** Whether the backend is up and its database answers ({@code GET /api/status}). */
public interface StatusQuery {

    boolean databaseUp();
}
