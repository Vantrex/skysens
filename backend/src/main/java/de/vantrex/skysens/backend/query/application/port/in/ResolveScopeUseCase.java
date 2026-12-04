package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.query.domain.EventScope;

/**
 * Turns the parsed scope parameters of a read request into its {@link EventScope}: resolves {@code member} against the
 * caller's co-op grants (403 if not shared), then parses the type filters. Controllers call it at the point of the
 * request where the access check has to happen, so the order of 400 and 403 answers stays as the API had it.
 */
public interface ResolveScopeUseCase {

    EventScope scope(AuthenticatedPlayer caller, ScopeRequest request);
}
