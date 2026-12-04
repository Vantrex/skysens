package de.vantrex.skysens.backend.coop.adapter.out.offline;

import de.vantrex.skysens.backend.auth.domain.Usernames;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Offline-mode UUIDs ({@code OfflinePlayer:<name>}), the accounts of dev clients logged in with the dev login. Only
 * with {@code skysens.coop.name-lookup=offline}, which only the local profile sets.
 */
public final class OfflineNameLookup implements NameLookup {

    @Override
    public Map<String, CoopMember> resolve(Collection<String> names) {
        Map<String, CoopMember> result = new LinkedHashMap<>();
        for (String name : names) {
            result.put(name, new CoopMember(Usernames.offlineUuid(name), name));
        }
        return result;
    }
}
