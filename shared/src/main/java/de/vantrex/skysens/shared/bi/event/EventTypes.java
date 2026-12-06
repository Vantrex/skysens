package de.vantrex.skysens.shared.bi.event;

/**
 * Every BI event type (see {@code docs/architecture/bi.md#v1-event-types}). Types are persisted names: never rename
 * one; a replacement is a new constant and the old one stays. Features use these constants, never inline strings.
 * The backend doesn't check types against this list, so a new type needs no backend release.
 */
public final class EventTypes {

    // Session (T005). MARK; attributes modVersion, reason. Delimit tracked time, see bi.md#tracked-and-not-tracked-periods.
    public static final String SESSION_START = "session.start";
    public static final String SESSION_END = "session.end";
    /** SPAN, key = island mode. Active (non-AFK) time, the basis for per-hour rates. */
    public static final String TIME_ACTIVE = "time.active";

    // Drops (T007)
    /** DELTA, key = item id, amount = count, coins = value at drop time. */
    public static final String DROP_ITEM = "drop.item";
    /** DELTA, key = chest kind ({@code DUNGEON_F7}), amount = 1, coins = revenue - cost. */
    public static final String DROP_CHEST = "drop.chest";
    /**
     * DELTA, key = {@code EXCAVATION}, amount = 1 per excavation at the Fossil Excavator, coins = loot value minus the
     * Suspicious Scrap used (T037). Attributes revenue, cost, costKnown, unpriced, empty, fossilDust, powder, loot,
     * activity, activityGroup.
     */
    public static final String FOSSIL_EXCAVATION = "fossil.excavation";

    // Fishing (T024)
    /**
     * DELTA, one per sea creature line, treasure and coin treasure. key = sea creature id ({@code LAVA_LEECH}), item id
     * (treasure) or {@code COINS}, amount = how many (a double hook is 2). coins only on {@code COINS}: the value of
     * treasure items is on their {@code drop.item}.
     */
    public static final String FISHING_CATCH = "fishing.catch";
    /** DELTA, key = trophy fish id ({@code BLOBFISH}), amount = 1, no coins (a trophy fish is valued when filleted). */
    public static final String FISHING_TROPHY = "fishing.trophy";
    /** DELTA, key = {@code TROPHY_FISH}, amount = fish filleted, coins = value of the Magmafish received. */
    public static final String FISHING_FILLET = "fishing.fillet";

    // Profit (T007)
    /** DELTA, key = activity, coins = amount. */
    public static final String PROFIT_GAIN = "profit.gain";

    // Bazaar (T008)
    public static final String BAZAAR_ORDER_PLACED = "bazaar.order.placed";
    /** MARK. */
    public static final String BAZAAR_ORDER_FILLED = "bazaar.order.filled";
    public static final String BAZAAR_ORDER_CLAIMED = "bazaar.order.claimed";
    public static final String BAZAAR_ORDER_CANCELLED = "bazaar.order.cancelled";
    public static final String BAZAAR_INSTANT = "bazaar.instant";
    /** SNAPSHOT, open units of an order; only from the legacy migration. */
    public static final String BAZAAR_ORDER_SNAPSHOT = "bazaar.order.snapshot";

    // Auction house (T008)
    public static final String AH_LISTED = "ah.listed";
    public static final String AH_SOLD = "ah.sold";
    public static final String AH_BOUGHT = "ah.bought";
    /** A bid commitment, never a spend: {@code coins} stays 0 and the bid is in the {@code price} attribute. */
    public static final String AH_BID = "ah.bid";
    /** DELTA: the coins of a lost bid came back, {@code coins} = +refund. */
    public static final String AH_BID_REFUNDED = "ah.bid.refunded";
    public static final String AH_CLAIMED = "ah.claimed";
    public static final String AH_CANCELLED = "ah.cancelled";

    // Coins and time (T009)
    /** DELTA, key = reason ({@code NPC_SELL}, {@code BANK}, ...), coins = signed purse diff. */
    public static final String COINS_CHANGE = "coins.change";
    /** SNAPSHOT, amount = purse balance. */
    public static final String COINS_PURSE = "coins.purse";
    /** SPAN, key = {@code ActivityType} name, amount = count. */
    public static final String ACTIVITY_SPAN = "activity.span";

    // Extras (T010)
    public static final String SLAYER_BOSS = "slayer.boss";
    public static final String DUNGEON_RUN = "dungeon.run";
    public static final String DIANA_BURROW = "diana.burrow";
    public static final String DIANA_MOB = "diana.mob";
    public static final String DIANA_TREASURE = "diana.treasure";
    public static final String PET_CHANGE = "pet.change";
    public static final String PET_LEVELUP = "pet.levelup";
    public static final String MINING_EVENT = "mining.event";
    public static final String GARDEN_VISITOR = "garden.visitor";
    /** MARK, key = pest id ({@code SLUG}), amount = 1 per kill (T028; from the kill loot line). */
    public static final String GARDEN_PEST = "garden.pest";
    /**
     * SPAN, key = the crop farmed most during the fever ({@code MELON}, {@code UNKNOWN}), amount = 1 per fever (T038). The
     * span is the fever ({@code occurredAt} = end). Attributes drops, dropRarities, blocksDuring, blocksOutside, complete.
     */
    public static final String GARDEN_CROP_FEVER = "garden.cropfever";
    /**
     * DELTA, key = visitor id ({@code MADAME_ELEANOR_Q_GOLDSWORTH_III}), amount = 1, coins = value of the item rewards
     * minus the required items (T028). Attributes rarity, revenue, cost, costKnown, copper, bits.
     */
    public static final String GARDEN_VISITOR_ACCEPTED = "garden.visitor.accepted";
    /**
     * DELTA, key = {@code GHOST}, one per kill (amount 1), from the Bestiary tab widget (T028). A jump of more than 50
     * kills between two readings is one event with amount = kills.
     */
    public static final String GHOST_KILL = "ghost.kill";
    /** DELTA, key = {@code MITHRIL}, {@code GEMSTONE} or {@code GLACITE}, amount = powder gained (T015/T028). */
    public static final String POWDER_GAIN = "powder.gain";
    public static final String MAYOR_CHANGE = "mayor.change";
    /** MARK, key = member name. Presence: a co-op member joined SkyBlock ("X joined SkyBlock."). */
    public static final String COOP_MEMBER_ONLINE = "coop.member.online";
    /** MARK, key = member name. Presence: a co-op member left SkyBlock. */
    public static final String COOP_MEMBER_OFFLINE = "coop.member.offline";
    /** MARK, key = member name. Membership: added to the co-op. */
    public static final String COOP_MEMBER_ADDED = "coop.member.added";
    /** MARK, key = member name. Membership: removed or kicked from the co-op. */
    public static final String COOP_MEMBER_REMOVED = "coop.member.removed";
    public static final String PLAYER_DEATH = "player.death";
    public static final String BITS_BALANCE = "bits.balance";
    public static final String MOTES_BALANCE = "motes.balance";
    /** DELTA, key = essence type (`WITHER`, `UNDEAD`, `CRIMSON`, ...), amount = essence gained, coins = its bazaar value when known (T015). */
    public static final String ESSENCE_GAIN = "essence.gain";
    /** SPAN, key = tier (`T5`), amount 1, duration = Kuudra's Hollow entered to "KUUDRA DOWN!" (T015). */
    public static final String KUUDRA_RUN = "kuudra.run";
    /** DELTA, key = skill (`FARMING`, `MINING`, ...), amount = XP gained (T014). */
    public static final String SKILL_XP = "skill.xp";
    /** MARK, key = skill, amount = the new level (T014). */
    public static final String SKILL_LEVELUP = "skill.levelup";

    // Networth (T074/T075, see docs/architecture/networth.md). Values are coins held, not gains: keep them out of sums
    // over all types. Category totals are SNAPSHOT, key = a NetworthCategories name, amount = buy order value,
    // coins = insta buy value.
    /** SNAPSHOT: everything (cosmetics and soulbound included). */
    public static final String NETWORTH_VALUE = "networth.value";
    /** SNAPSHOT: the non-cosmetic run. */
    public static final String NETWORTH_VALUE_NONCOSMETIC = "networth.value.noncosmetic";
    /** SNAPSHOT: the soulbound part of {@link #NETWORTH_VALUE}. */
    public static final String NETWORTH_SOULBOUND = "networth.soulbound";
    /** SNAPSHOT: the soulbound part of {@link #NETWORTH_VALUE_NONCOSMETIC}. */
    public static final String NETWORTH_SOULBOUND_NONCOSMETIC = "networth.soulbound.noncosmetic";
    /** SNAPSHOT, key = container key ({@code ENDER_CHEST_3}), amount = item count, coins = buy order value. */
    public static final String NETWORTH_CONTAINER = "networth.container";
    /**
     * MARK, one item change (kept {@link EventLimits#NETWORTH_ITEM_RETENTION_DAYS} days). key = item id, amount = count
     * (0 for {@code REMOVE}), coins = buy order value.
     */
    public static final String NETWORTH_ITEM = "networth.item";
    /** MARK, closes a reading: seq, base, full, items, changes, unpriced; amount = buy order total, coins = insta buy total. */
    public static final String NETWORTH_READING = "networth.reading";

    /** Prefix of every networth type. */
    public static final String NETWORTH_PREFIX = "networth.";

    private EventTypes() {
    }
}
