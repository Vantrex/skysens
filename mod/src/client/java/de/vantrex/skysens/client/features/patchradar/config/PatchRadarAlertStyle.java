package de.vantrex.skysens.client.features.patchradar.config;

/** How a patch radar alert is shown. The constant names are persisted: never rename one. */
public enum PatchRadarAlertStyle {
    CHAT("Chat"),
    TITLE("Title"),
    BOTH("Both");

    private final String label;

    PatchRadarAlertStyle(String label) {
        this.label = label;
    }

    public boolean chat() {
        return this != TITLE;
    }

    public boolean title() {
        return this != CHAT;
    }

    @Override
    public String toString() {
        return label;
    }
}
