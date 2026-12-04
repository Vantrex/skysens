package de.vantrex.skysens.backend.progress.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the backend keeps of one SkyBlock profile from Hypixel's {@code /v2/skyblock/profiles}: only the fields
 * collections and minions need. Stored as JSON (a cache, see {@code skyblock_progress}); field names are part of the
 * stored JSON, so a rename needs a new stored-data version.
 *
 * @param profileId          profile UUID
 * @param name               Hypixel's {@code cute_name}, or {@code null}
 * @param selected           whether it was the selected profile at the time of the fetch
 * @param gameMode           {@code game_mode} ({@code ironman}, ...), {@code null} for normal profiles
 * @param minionSlotUpgrades tier of the community upgrade {@code minion_slots} (0 if none)
 * @param members            current members (members with a deletion notice are left out)
 */
public record SkyblockProfile(UUID profileId, String name, boolean selected, String gameMode,
        int minionSlotUpgrades, List<Member> members) {

    public SkyblockProfile {
        members = List.copyOf(members);
    }

    /** Whether {@code player} is a current member. */
    public boolean hasMember(UUID player) {
        return members.stream().anyMatch(m -> m.uuid().equals(player));
    }

    /**
     * Whether this profile is a negative result for {@code player}: not a member, or their Collections API setting is
     * off. Negative results are reused for a shorter time, so a changed setting shows up sooner.
     */
    public boolean negativeFor(UUID player) {
        return members.stream().noneMatch(m -> m.uuid().equals(player) && m.collection() != null);
    }

    /**
     * One member of a profile.
     *
     * @param uuid              member UUID
     * @param collection        amount per collection id; {@code null} if the member's Collections API setting is off
     * @param craftedGenerators crafted minion tiers as Hypixel writes them ({@code WHEAT_11})
     */
    public record Member(UUID uuid, Map<String, Long> collection, List<String> craftedGenerators) {

        public Member {
            collection = collection == null ? null : Map.copyOf(collection);
            craftedGenerators = craftedGenerators == null ? List.of() : List.copyOf(craftedGenerators);
        }
    }
}
