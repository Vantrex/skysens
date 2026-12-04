package de.vantrex.skysens.backend.coop.application.port.out;

import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.util.Collection;
import java.util.Map;

/** Resolves Minecraft names to accounts for share grants. */
public interface NameLookup {

    /**
     * The accounts of {@code names}, keyed by the name as given. A name that is no account is missing from the map.
     *
     * @throws LookupUnavailableException if the lookup service can't answer now (nothing may be decided then)
     */
    Map<String, CoopMember> resolve(Collection<String> names);

    /** The lookup service is down, slow or rate-limits us. */
    class LookupUnavailableException extends RuntimeException {
        public LookupUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
