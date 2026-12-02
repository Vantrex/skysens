package de.vantrex.skysens.shared.bi.event;

/** Values of the {@link AttributeKeys#REASON} attribute of {@code session.start}/{@code session.end}. Persisted names. */
public final class SessionReasons {

    public static final String JOIN = "JOIN";
    public static final String QUIT = "QUIT";
    public static final String BI_ON = "BI_ON";
    public static final String BI_OFF = "BI_OFF";
    public static final String SHUTDOWN = "SHUTDOWN";
    /** The SkyBlock profile was switched without leaving SkyBlock: ends the old profile's session, starts the new one's. */
    public static final String PROFILE = "PROFILE";

    private SessionReasons() {
    }
}
