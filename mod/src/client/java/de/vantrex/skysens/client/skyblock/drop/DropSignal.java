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
    TREASURE

}
