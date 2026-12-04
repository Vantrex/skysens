package de.vantrex.skysens.backend.progress.domain;

import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.CollectionProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MemberAmountDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MinionProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MinionTypeDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.ProfileProgressDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Turns a stored profile into what the mod shows. Privacy: amounts of other members appear only for the members in
 * {@code sharingMembers} (those who share their data with the caller through co-op sharing); everyone else is only in
 * the totals, which the game shows to every member as well.
 */
public final class ProgressCalculator {

    private ProgressCalculator() {
    }

    /**
     * @param profile        the profile
     * @param caller         the logged-in player (a member of the profile)
     * @param sharingMembers other members who share with the caller, with their names (a name may be {@code null})
     * @param catalogs       Hypixel's collection and minion lists ({@link Catalogs#EMPTY} if not loaded)
     */
    public static ProfileProgressDto progress(SkyblockProfile profile, UUID caller, Map<UUID, String> sharingMembers,
            Catalogs catalogs) {
        SkyblockProfile.Member own = profile.members().stream().filter(m -> m.uuid().equals(caller)).findFirst()
                .orElse(null);
        int othersWithoutApi = (int) profile.members().stream()
                .filter(m -> !m.uuid().equals(caller) && m.collection() == null).count();
        List<SkyblockProfile.Member> shared = profile.members().stream()
                .filter(m -> !m.uuid().equals(caller) && sharingMembers.containsKey(m.uuid()))
                .sorted(Comparator.comparing(m -> m.uuid().toString()))
                .toList();
        return new ProfileProgressDto(profile.profileId().toString(), profile.name(), profile.selected(),
                profile.gameMode(), profile.members().size(), own != null && own.collection() != null,
                othersWithoutApi, collections(profile, own, shared, sharingMembers, catalogs),
                minions(profile, catalogs));
    }

    private static List<CollectionProgressDto> collections(SkyblockProfile profile, SkyblockProfile.Member own,
            List<SkyblockProfile.Member> shared, Map<UUID, String> names, Catalogs catalogs) {
        Map<String, Long> totals = new TreeMap<>();
        for (SkyblockProfile.Member member : profile.members()) {
            if (member.collection() != null) {
                member.collection().forEach((id, amount) -> totals.merge(id, Math.max(0, amount), Long::sum));
            }
        }
        List<CollectionProgressDto> result = new ArrayList<>();
        Set<String> listed = new LinkedHashSet<>();
        for (Catalogs.Category category : catalogs.collections()) {
            for (Catalogs.CollectionInfo info : category.items()) {
                if (listed.add(info.id())) {
                    long total = totals.getOrDefault(info.id(), 0L);
                    result.add(collection(info.id(), category.id(), info.name(), info.tierAmounts(), total, own,
                            shared, names));
                }
            }
        }
        // Collections Hypixel's list doesn't know (new ones, or the list isn't loaded): amounts without tiers.
        totals.forEach((id, total) -> {
            if (!listed.contains(id)) {
                result.add(collection(id, null, id, null, total, own, shared, names));
            }
        });
        return result;
    }

    private static CollectionProgressDto collection(String id, String category, String name, List<Long> tierAmounts,
            long total, SkyblockProfile.Member own, List<SkyblockProfile.Member> shared, Map<UUID, String> names) {
        Integer tier = null;
        Integer maxTier = null;
        Long nextTierAt = null;
        if (tierAmounts != null) {
            int reached = 0;
            while (reached < tierAmounts.size() && tierAmounts.get(reached) <= total) {
                reached++;
            }
            tier = reached;
            maxTier = tierAmounts.size();
            nextTierAt = reached < tierAmounts.size() ? tierAmounts.get(reached) : null;
        }
        Long ownAmount = own == null || own.collection() == null ? null : own.collection().getOrDefault(id, 0L);
        List<MemberAmountDto> members = shared.stream()
                .map(m -> new MemberAmountDto(m.uuid().toString(), names.get(m.uuid()),
                        m.collection() == null ? null : m.collection().getOrDefault(id, 0L)))
                .toList();
        return new CollectionProgressDto(id, category, name, tier, maxTier, total, ownAmount, nextTierAt, members);
    }

    private static MinionProgressDto minions(SkyblockProfile profile, Catalogs catalogs) {
        Map<String, Set<Integer>> crafted = new TreeMap<>();
        for (SkyblockProfile.Member member : profile.members()) {
            for (String generator : member.craftedGenerators()) {
                int split = generator.lastIndexOf('_');
                if (split <= 0) {
                    continue;
                }
                try {
                    int tier = Integer.parseInt(generator.substring(split + 1));
                    if (tier > 0) {
                        crafted.computeIfAbsent(generator.substring(0, split), k -> new TreeSet<>()).add(tier);
                    }
                } catch (NumberFormatException e) {
                    // not "<TYPE>_<tier>": ignored
                }
            }
        }
        int unique = crafted.values().stream().mapToInt(Set::size).sum();
        List<MinionTypeDto> types = new ArrayList<>();
        Set<String> listed = new LinkedHashSet<>();
        catalogs.minions().stream().sorted(Comparator.comparing(Catalogs.MinionType::name)).forEach(type -> {
            if (listed.add(type.id())) {
                types.add(new MinionTypeDto(type.id(), type.name(), type.maxTier(),
                        List.copyOf(crafted.getOrDefault(type.id(), Set.of()))));
            }
        });
        crafted.forEach((id, tiers) -> {
            if (!listed.contains(id)) {
                types.add(new MinionTypeDto(id, id, null, List.copyOf(tiers)));
            }
        });
        return new MinionProgressDto(unique, MinionSlots.slots(unique) + profile.minionSlotUpgrades(),
                MinionSlots.nextSlotAt(unique), profile.minionSlotUpgrades(), types);
    }
}
