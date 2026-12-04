package de.vantrex.skysens.backend.progress.adapter.out.hypixel;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The parts of Hypixel's answers the backend reads, and their mapping to the domain. Every other field (inventories,
 * banking, skills, ...) is skipped while parsing and never stored. Paths in the profiles answer, per member:
 * {@code collection} (missing when the member's Collections API setting is off), {@code player_data.crafted_generators}
 * and {@code profile.deletion_notice}; per profile: {@code community_upgrades.upgrade_states}.
 */
final class HypixelJson {

    private static final Pattern ROMAN_SUFFIX = Pattern.compile("\\s+[IVXLC]+$");
    static final String MINION_SLOTS_UPGRADE = "minion_slots";

    private HypixelJson() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProfilesBody(Boolean success, List<ProfileJson> profiles) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProfileJson(@JsonProperty("profile_id") String profileId, @JsonProperty("cute_name") String cuteName,
            Boolean selected, @JsonProperty("game_mode") String gameMode,
            @JsonProperty("community_upgrades") CommunityUpgrades communityUpgrades, Map<String, MemberJson> members) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MemberJson(Map<String, Long> collection, @JsonProperty("player_data") PlayerData playerData,
            MemberProfile profile) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MemberProfile(@JsonProperty("deletion_notice") Object deletionNotice) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PlayerData(@JsonProperty("crafted_generators") List<String> craftedGenerators) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CommunityUpgrades(@JsonProperty("upgrade_states") List<UpgradeState> upgradeStates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record UpgradeState(String upgrade, Integer tier) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ThrottleBody(Boolean global) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CollectionsBody(Boolean success, LinkedHashMap<String, CategoryJson> collections) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CategoryJson(String name, LinkedHashMap<String, CollectionJson> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CollectionJson(String name, Integer maxTiers, List<TierJson> tiers) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TierJson(Integer tier, Long amountRequired) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ItemsBody(Boolean success, List<ItemJson> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ItemJson(String id, String name, String generator, @JsonProperty("generator_tier") Integer generatorTier) {
    }

    /**
     * The profiles {@code player} is a current member of. Profiles the player left (their member entry has a deletion
     * notice) are dropped, and so are other members who left.
     */
    static List<SkyblockProfile> profiles(ProfilesBody body, UUID player) {
        if (body.profiles() == null) {
            return List.of(); // Hypixel answers "profiles": null for a player without SkyBlock profiles
        }
        List<SkyblockProfile> result = new ArrayList<>();
        for (ProfileJson profile : body.profiles()) {
            UUID profileId = uuid(profile.profileId());
            if (profileId == null || profile.members() == null) {
                continue;
            }
            List<SkyblockProfile.Member> members = new ArrayList<>();
            boolean playerIsMember = false;
            for (Map.Entry<String, MemberJson> entry : profile.members().entrySet()) {
                UUID uuid = uuid(entry.getKey());
                MemberJson member = entry.getValue();
                if (uuid == null || member == null || left(member)) {
                    continue;
                }
                playerIsMember |= uuid.equals(player);
                List<String> crafted = member.playerData() == null ? null : member.playerData().craftedGenerators();
                members.add(new SkyblockProfile.Member(uuid, member.collection() == null ? null
                        : withoutNullValues(member.collection()), crafted == null ? null
                        : crafted.stream().filter(Objects::nonNull).toList()));
            }
            if (playerIsMember) {
                result.add(new SkyblockProfile(profileId, profile.cuteName(), Boolean.TRUE.equals(profile.selected()),
                        profile.gameMode(), minionSlotUpgrades(profile.communityUpgrades()), members));
            }
        }
        return result;
    }

    private static boolean left(MemberJson member) {
        return member.profile() != null && member.profile().deletionNotice() != null;
    }

    private static Map<String, Long> withoutNullValues(Map<String, Long> collection) {
        Map<String, Long> result = new LinkedHashMap<>();
        collection.forEach((id, amount) -> {
            if (id != null && amount != null) {
                result.put(id, amount);
            }
        });
        return result;
    }

    private static int minionSlotUpgrades(CommunityUpgrades upgrades) {
        if (upgrades == null || upgrades.upgradeStates() == null) {
            return 0;
        }
        return upgrades.upgradeStates().stream()
                .filter(s -> s != null && MINION_SLOTS_UPGRADE.equals(s.upgrade()) && s.tier() != null)
                .mapToInt(UpgradeState::tier)
                .max().orElse(0);
    }

    /** Collection categories in Hypixel's order. */
    static List<Catalogs.Category> categories(CollectionsBody body) {
        if (body.collections() == null) {
            return List.of();
        }
        List<Catalogs.Category> result = new ArrayList<>();
        body.collections().forEach((categoryId, category) -> {
            if (category == null || category.items() == null) {
                return;
            }
            List<Catalogs.CollectionInfo> items = new ArrayList<>();
            category.items().forEach((id, item) -> {
                if (item == null) {
                    return;
                }
                List<Long> amounts = item.tiers() == null ? List.of() : item.tiers().stream()
                        .filter(t -> t != null && t.tier() != null && t.amountRequired() != null)
                        .sorted(Comparator.comparing(TierJson::tier))
                        .map(TierJson::amountRequired)
                        .toList();
                items.add(new Catalogs.CollectionInfo(id, item.name() == null ? id : item.name(), amounts));
            });
            result.add(new Catalogs.Category(categoryId, items));
        });
        return result;
    }

    /** Minion types from the minion items ({@code generator}, {@code generator_tier}), sorted by id. */
    static List<Catalogs.MinionType> minionTypes(ItemsBody body) {
        if (body.items() == null) {
            return List.of();
        }
        Map<String, Integer> maxTier = new LinkedHashMap<>();
        Map<String, ItemJson> lowest = new LinkedHashMap<>();
        for (ItemJson item : body.items()) {
            if (item == null || item.generator() == null || item.generatorTier() == null) {
                continue;
            }
            maxTier.merge(item.generator(), item.generatorTier(), Math::max);
            lowest.merge(item.generator(), item, (a, b) -> a.generatorTier() <= b.generatorTier() ? a : b);
        }
        return maxTier.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> {
                    String name = lowest.get(e.getKey()).name();
                    name = name == null ? e.getKey() : ROMAN_SUFFIX.matcher(name).replaceFirst("");
                    return new Catalogs.MinionType(e.getKey(), name, e.getValue());
                })
                .toList();
    }

    /** A UUID with or without dashes, or {@code null}. */
    static UUID uuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            if (value.length() == 36) {
                return UUID.fromString(value);
            }
            if (value.length() == 32) {
                return new UUID(Long.parseUnsignedLong(value.substring(0, 16), 16),
                        Long.parseUnsignedLong(value.substring(16), 16));
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return null;
    }
}
