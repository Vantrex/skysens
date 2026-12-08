package de.vantrex.skysens.backend.patchradar.domain;

/** Which way a patch note is expected to move an item's price. Sent to the mod as is. */
public enum Direction {
    /** Demand rises or supply falls: the price is expected to rise. */
    UP,
    /** Supply rises or demand falls: the price is expected to fall. */
    DOWN
}
