package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * {@code GET /me/skyblock/progress}: the caller's current collections and crafted-minion progress, read by the backend
 * from the Hypixel API with its own key (never by the mod). Current state only, no history: Hypixel's API policy
 * forbids building a history from polled player data (see {@code docs/architecture/bi.md#collections-and-minions}).
 * The call never waits for Hypixel: it answers with what the backend has and says in {@link #status()} whether a fetch
 * is pending.
 *
 * @param status            one of {@link SkyblockProgressStatus}
 * @param unavailableReason with {@link SkyblockProgressStatus#UNAVAILABLE}: one of the reasons in
 *                          {@link SkyblockProgressStatus}; otherwise {@code null}
 * @param fetchedAt         epoch millis of the Hypixel fetch {@link #progress()} comes from; {@code null} without data
 * @param nextRefreshAt     epoch millis from which the backend fetches again when asked; {@code null} without data
 * @param retryAfterSeconds when to ask again to pick up a pending fetch; {@code null} when there is nothing to wait for
 * @param progress          the profile's progress, or {@code null} while there is no data for it yet
 */
public record SkyblockProgressDto(String status, String unavailableReason, Long fetchedAt, Long nextRefreshAt,
        Integer retryAfterSeconds, ProfileProgressDto progress) {

    /**
     * One SkyBlock profile.
     *
     * @param profileId                    profile UUID
     * @param profileName                  Hypixel's name of the profile ({@code "Lemon"}), or {@code null}
     * @param selected                     whether it is the profile selected in game at the time of the fetch
     * @param gameMode                     {@code ironman}, {@code island}, {@code bingo}, or {@code null} for normal
     * @param members                      number of current members (1 = solo)
     * @param collectionsApiEnabled        whether the caller's Collections API setting is on (else
     *                                     {@link CollectionProgressDto#own()} is {@code null})
     * @param membersWithoutCollectionsApi other members whose Collections API setting is off: their amounts are
     *                                     missing from the totals, so a total can be lower than the game shows
     * @param collections                  every collection Hypixel lists, in Hypixel's category and item order;
     *                                     collections the profile has but the list doesn't know come last
     * @param minions                      crafted-minion progress of the profile
     */
    public record ProfileProgressDto(String profileId, String profileName, Boolean selected, String gameMode,
            Integer members, Boolean collectionsApiEnabled, Integer membersWithoutCollectionsApi,
            List<CollectionProgressDto> collections, MinionProgressDto minions) {
    }

    /**
     * One collection. Tiers count the profile's total, as in game.
     *
     * @param id         Hypixel's collection id ({@code WHEAT}, {@code INK_SACK:3})
     * @param category   {@code FARMING}, {@code MINING}, ...; {@code null} if Hypixel's collection list doesn't know it
     * @param name       display name, or the id if unknown
     * @param tier       tiers reached (0 = none); {@code null} if the tiers are unknown
     * @param maxTier    number of tiers; {@code null} if unknown
     * @param total      the profile's total (the caller plus every member whose Collections API is on)
     * @param own        the caller's own amount; {@code null} if the caller's Collections API is off
     * @param nextTierAt total needed for the next tier; {@code null} when maxed or unknown
     * @param members    amounts of the other members who share their data with the caller (co-op sharing); never
     *                   members who don't share
     */
    public record CollectionProgressDto(String id, String category, String name, Integer tier, Integer maxTier,
            Long total, Long own, Long nextTierAt, List<MemberAmountDto> members) {
    }

    /**
     * A sharing co-op member's amount.
     *
     * @param uuid   member UUID
     * @param name   the member's name at their last SkySens login, or {@code null} if unknown
     * @param amount their amount; {@code null} if their Collections API is off
     */
    public record MemberAmountDto(String uuid, String name, Long amount) {
    }

    /**
     * Crafted minions of the profile (all members together, as in game). Placed minions (fuel, storage, upgrades)
     * are not in the Hypixel API.
     *
     * @param uniqueCrafted unique minion tiers crafted
     * @param slots         minion slots: from the unique count plus the community slot upgrades
     * @param nextSlotAt    unique count that gives the next slot, or {@code null} at the last one
     * @param slotUpgrades  community "Minion Slots" upgrade tier (included in {@link #slots()})
     * @param types         every minion type Hypixel lists (sorted by name), plus crafted types it doesn't list
     */
    public record MinionProgressDto(Integer uniqueCrafted, Integer slots, Integer nextSlotAt, Integer slotUpgrades,
            List<MinionTypeDto> types) {
    }

    /**
     * One minion type.
     *
     * @param id      Hypixel's generator id ({@code WHEAT}, {@code NETHER_WARTS})
     * @param name    display name ({@code Wheat Minion}), or the id if unknown
     * @param maxTier highest tier; {@code null} if unknown
     * @param crafted crafted tiers, ascending
     */
    public record MinionTypeDto(String id, String name, Integer maxTier, List<Integer> crafted) {
    }
}
