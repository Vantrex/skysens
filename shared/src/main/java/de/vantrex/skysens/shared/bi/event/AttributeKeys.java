package de.vantrex.skysens.shared.bi.event;

/**
 * Keys of {@link de.vantrex.skysens.shared.bi.api.EventDto#attributes()} used by the v1 event types (see
 * {@code docs/architecture/bi.md#v1-event-types}). Attribute keys are persisted names: never rename one.
 * Attributes are for display only; the backend never aggregates or filters on them.
 */
public final class AttributeKeys {

    // session.start / session.end
    public static final String MOD_VERSION = "modVersion";
    /** Why recording started or stopped, one of {@link SessionReasons}. */
    public static final String REASON = "reason";
    /**
     * On {@code session.start} (with {@code profileId} set): the SkyBlock profile's name ({@code "Lemon"}). The
     * backend stores it on the profile; the newest one wins. At most {@link EventLimits#MAX_PROFILE_NAME_LENGTH} chars.
     */
    public static final String PROFILE_NAME = "profileName";

    // Drops, profit
    public static final String RARITY = "rarity";
    public static final String MAGIC_FIND = "magicFind";
    public static final String ACTIVITY = "activity";
    /**
     * The broad group of {@code activity} (T028): {@code Mining} (Corpses, Crystal Nucleus, Mining), {@code Garden}
     * (Pests, Garden) or {@code Ghosts}. On {@code profit.gain}, {@code drop.item}, {@code drop.chest} and the grind events.
     */
    public static final String ACTIVITY_GROUP = "activityGroup";
    /** On a mining {@code drop.chest}: the powder of the reward block, e.g. {@code GEMSTONE:122} (display only, T028). */
    public static final String POWDER = "powder";
    /** On a corpse {@code drop.chest}: {@code true} when "LUCKY! Your Resourceful perk saved your key" came with it (T028). */
    public static final String KEY_SAVED = "keySaved";
    /** On {@code garden.cropfever}: how many bonus crop drops the fever gave, and {@code UNCOMMON:3,RARE:1} by rarity (T038). */
    public static final String DROPS = "drops";
    public static final String DROP_RARITIES = "dropRarities";
    /** On {@code garden.cropfever}: crops broken (client break clicks, not the collection count) during the fever, and since the previous fever ended (T038). */
    public static final String BLOCKS_DURING = "blocksDuring";
    public static final String BLOCKS_OUTSIDE = "blocksOutside";
    /** On {@code garden.visitor.accepted}: the Copper and Bits rewarded, as amounts (not valued, T028). */
    public static final String COPPER = "copper";
    public static final String BITS = "bits";
    /** On {@code fossil.excavation}: {@code true} for "You didn't find anything. Maybe next time!" (T037). */
    public static final String EMPTY = "empty";
    /** On {@code fossil.excavation}: the Fossil Dust gained (valued as a 500th of a Suspicious Scrap, T037). */
    public static final String FOSSIL_DUST = "fossilDust";
    /** On {@code fossil.excavation}: the loot as {@code Name:amount} pairs, comma-separated, cut at the attribute length limit (T037). */
    public static final String LOOT = "loot";
    public static final String REVENUE = "revenue";
    public static final String COST = "cost";
    public static final String CHEST = "chest";
    /** On {@code drop.chest}: where the prices came from, e.g. {@code SkyHanni}, {@code SkySens} or both comma-separated. */
    public static final String PRICE_SOURCE = "priceSource";
    /** On {@code drop.chest}: {@code false} if the chest's cost or a key price was unknown (the cost then counts what is known, keys as 0). */
    public static final String COST_KNOWN = "costKnown";
    /** On {@code drop.chest}: how many reward lines had no price (valued 0). */
    public static final String UNPRICED = "unpriced";
    /** On {@code drop.chest}: the essence in the chest as Hypixel shows it, {@code WITHER:91,UNDEAD:120}. */
    public static final String ESSENCE = "essence";
    /** On {@code drop.chest}: the coin value of that essence. */
    public static final String ESSENCE_VALUE = "essenceValue";
    /** On {@code drop.chest}: how a Kuudra key was priced when it is in no price feed: {@code recipe} or {@code estimate} (reputation unknown, no Emissary discount). */
    public static final String KEY_COST = "keyCost";
    /** On {@code drop.chest} with Crimson Essence: the bonus in percent, {@code pet=15.00,shard=7.00}; {@code shard=unknown} added if the attributes were never read. */
    public static final String ESSENCE_BONUS = "essenceBonus";
    /**
     * On {@code drop.item}: which message reported the drop, one of {@code RARE_DROP}, {@code PET_DROP},
     * {@code COMPACT} (the Compact enchantment), {@code SACK} (a "[Sacks]" summary) or {@code TREASURE} (a fishing "GOOD CATCH!" line), see bi.md#drops-t027.
     */
    public static final String SIGNAL = "signal";
    /**
     * On {@code diana.treasure} with key {@code COINS}: {@code "true"} when the dug-out coins reached the purse,
     * {@code "false"} when a levelling Crown of Avarice took them (no profit), see bi.md#diana-t025.
     */
    public static final String CREDITED = "credited";
    /** On {@code drop.item} and {@code profit.gain}: the slayer boss key ({@code REVENANT_5}) of a slayer quest, if known. */
    public static final String SLAYER_BOSS = "slayerBoss";

    // Fishing (T024)
    /** On {@code fishing.catch}: {@code SEA_CREATURE} or {@code TREASURE}. */
    public static final String KIND = "kind";
    /** On {@code fishing.catch}: {@code "true"} for a double hook (the amount already counts both). */
    public static final String DOUBLE = "double";
    /** On {@code fishing.trophy}: {@code BRONZE}, {@code SILVER}, {@code GOLD} or {@code DIAMOND}. */
    public static final String TIER = "tier";

    // Bazaar / AH
    /** {@code BUY} or {@code SELL}. */
    /** The item's display name as the chat shows it, next to the item id in {@code key}. */
    public static final String ITEM = "item";
    public static final String SIDE = "side";
    public static final String PRICE_PER_UNIT = "pricePerUnit";
    public static final String TAX = "tax";
    public static final String BIN = "bin";
    public static final String PRICE = "price";
    public static final String FILLED = "filled";
    public static final String COMPLETE = "complete";
    /** {@code "true"} on {@code ah.cancelled} when the auction ran out unsold and the item was claimed back. */
    public static final String EXPIRED = "expired";

    // Activities and extras
    public static final String LABEL = "label";
    /** {@code kuudra.run}: how the run ended (`COMPLETED`; failures have no known message). */
    public static final String RESULT = "result";
    public static final String SPAWN_TO_KILL_MS = "spawnToKillMs";
    public static final String RNG_METER = "rngMeter";
    public static final String SCORE = "score";
    public static final String RANK = "rank";
    public static final String DEATHS = "deaths";
    public static final String DUNGEON_CLASS = "class";
    public static final String PERKS = "perks";

    // Legacy import (bi.md#migration-of-existing-data)
    public static final String UPTIME_MS = "uptimeMs";
    public static final String EVENTS = "events";
    /** {@code overall} or {@code activity}: imported totals that must not be added up twice. */
    public static final String LEGACY_SCOPE = "legacyScope";

    // networth.item (T074/T075); at most 14 of the 16 attributes. {@link #UNPRICED} is shared with drop.chest.
    /** One of {@link de.vantrex.skysens.shared.bi.event.NetworthItemOps}. */
    public static final String NW_OP = "op";
    /** Item identity (hashed, never a raw item uuid). */
    public static final String NW_UID = "uid";
    /** Container key the item is in. */
    public static final String NW_CONTAINER = "container";
    /** Stripped display name, cut to {@link EventLimits#MAX_ATTRIBUTE_VALUE_LENGTH}. */
    public static final String NW_NAME = "name";
    /** Insta buy value. */
    public static final String NW_INSTA_BUY = "ib";
    /** Non-cosmetic buy order value. */
    public static final String NW_NON_COSMETIC = "nc";
    /** Non-cosmetic insta buy value. */
    public static final String NW_NON_COSMETIC_INSTA_BUY = "ncib";
    /** {@code true}: the whole item is soulbound. */
    public static final String NW_SOULBOUND = "sb";
    /** Soulbound portion of a tradeable item, buy order value; absent when 0. */
    public static final String NW_SOULBOUND_VALUE = "sbv";
    /** Soulbound portion, insta buy value; absent when 0. */
    public static final String NW_SOULBOUND_INSTA_BUY = "sbib";
    /** {@code true}: cosmetic item. */
    public static final String NW_COSMETIC = "cos";
    /** Pet level. */
    public static final String NW_LEVEL = "lvl";
    /** Sequence number of the reading the event belongs to. */
    public static final String NW_READING = "reading";

    // networth.reading and networth.container
    /** Reading sequence per account and profile, +1 per reading. */
    public static final String NW_SEQ = "seq";
    /** {@link #NW_SEQ} of the previous sent reading; absent for a full list. */
    public static final String NW_BASE = "base";
    /** {@code true} when the reading is a full item list. */
    public static final String NW_FULL = "full";
    /** Items in the reading, and (reading marker) {@code changes} sent. */
    public static final String NW_ITEMS = "items";
    public static final String NW_CHANGES = "changes";
    /** Category snapshots: oldest container reading in the category, epoch millis. */
    public static final String NW_LAST_SEEN = "lastSeen";
    /** networth.container: epoch millis of the reading and its source ({@code MENU}, {@code INVENTORY}, {@code TAB_LIST}, {@code CHAT_DELTA}). */
    public static final String NW_READ_AT = "readAt";
    public static final String NW_SOURCE = "source";

    private AttributeKeys() {
    }
}
