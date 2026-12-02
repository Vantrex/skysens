package de.vantrex.skysens.client.skyblock.drop;

/**
 * Which Hypixel message reported a drop. The constant names are persisted (BI attribute {@code signal} of
 * {@code drop.item}): never rename one.
 */
public enum DropSignal {

    /** "RARE DROP! ...", "VERY RARE DROP! ...", "CRAZY RARE DROP! ...", "INSANE DROP! ...", "PRAY TO RNGESUS DROP! ...". */
    RARE_DROP,
    /** "PET DROP! ...". */
    PET_DROP,
    /** "COMPACT! You found an Enchanted Hard Stone!": the Compact enchantment's bonus item, a real extra drop. */
    COMPACT,
    /** An item that went straight into a sack, from a "[Sacks] +N items. (Last Ns.)" summary. */
    SACK,
    /** "GOOD CATCH! You caught a Raw Cod x16!": a fishing treasure ("GOOD/GREAT/OUTSTANDING [JUNK] CATCH!"), T024. */
    TREASURE,
    /**
     * "PRISTINE! You found  Flawed Peridot Gemstone x21!": a gemstone that dropped one quality higher while mining (T028).
     * The gems may go into a sack; that summary entry is used up only if its window contains the line.
     */
    PRISTINE,
    /**
     * "You received 39x Enchanted Red Mushroom for killing a Slug!": the guaranteed loot of a Garden pest (T028). Sack
     * matching as for {@link #PRISTINE}.
     */
    PEST,
    /**
     * "UNCOMMON DROP! You dropped 24x Enchanted Melon Slice!": a bonus crop while a Crop Fever is active (T038), any
     * rarity. The crops also go into a sack; that summary entry is used up by the line.
     */
    CROP_FEVER

}
