package de.vantrex.skysens.shared.bi.event;

/** Values of {@link de.vantrex.skysens.shared.bi.api.EventDto#source()}: who produced the value. Persisted names. */
public final class EventSources {

    public static final String SKYSENS = "skysens";
    public static final String SKYHANNI = "skyhanni";
    /** Legacy migration of the local files. */
    public static final String IMPORT = "import";

    private EventSources() {
    }
}
