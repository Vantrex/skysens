package de.vantrex.skysens.backend.query.application.port.out;

import de.vantrex.skysens.backend.query.domain.CoverageCalculator;
import de.vantrex.skysens.backend.query.domain.EventScope;
import java.util.List;

/** The session data {@link CoverageCalculator} works on. */
public interface CoverageRepository {

    /**
     * The sessions of the scope's owners that contain a session marker and overlap the scope's range, with their
     * markers and, unless the profile filter is {@code Any}, their profile changes. The scope's type and attribute
     * filters are ignored.
     */
    List<CoverageCalculator.Session> sessions(EventScope scope);
}
