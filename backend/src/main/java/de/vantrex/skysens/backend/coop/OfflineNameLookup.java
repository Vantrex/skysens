package de.vantrex.skysens.backend.coop;

import de.vantrex.skysens.backend.auth.Usernames;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Offline-mode UUIDs ({@code OfflinePlayer:<name>}), the accounts of dev clients logged in with the dev login. Only
 * with {@code skysens.coop.name-lookup=offline}, which only the local profile sets.
 */
final class OfflineNameLookup implements NameLookup {

    @Override
    public Map<String, CoopShareRepository.Member> resolve(Collection<String> names) {
        Map<String, CoopShareRepository.Member> result = new LinkedHashMap<>();
        for (String name : names) {
            result.put(name, new CoopShareRepository.Member(Usernames.offlineUuid(name), name));
        }
        return result;
    }
}
