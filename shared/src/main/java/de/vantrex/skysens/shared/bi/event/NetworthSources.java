package de.vantrex.skysens.shared.bi.event;

/** Values of the {@link AttributeKeys#NW_SOURCE} attribute of {@code networth.container}. Persisted names. */
public final class NetworthSources {

    /** Read from an open menu. */
    public static final String MENU = "MENU";
    /** The player's own inventory or armor slots. */
    public static final String INVENTORY = "INVENTORY";
    /** The tab list (e.g. the Profile widget's bank line, abbreviated). */
    public static final String TAB_LIST = "TAB_LIST";
    /** A menu baseline updated by sack chat deltas. */
    public static final String CHAT_DELTA = "CHAT_DELTA";

    private NetworthSources() {
    }
}
