package de.vantrex.skysens.client.features.sensitivity;

/**
 * Value handling of the per-location and per-zone sensitivity, free of Minecraft. Saved values use the client's 0-1
 * scale, the config sliders 1-100.
 */
final class SensitivityValues {

    private SensitivityValues() {
    }

    static float sliderToSaved(float slider) {
        return slider / 100F;
    }

    static float savedToSlider(float saved) {
        // rounded, not truncated: 0.53F * 100 is just below 53, and the slider writes what it shows back
        return Math.round(saved * 100);
    }

    /** The sensitivity to apply, or null if no custom value applies. */
    static Float applied(boolean enabled, Float saved) {
        return enabled ? saved : null;
    }

    /**
     * Older builds saved the 0-100 slider value for zones whose slider was never moved. No valid saved value is above 1,
     * so anything above is brought back to the 0-1 scale.
     */
    static Float repair(Float saved) {
        if (saved != null && saved > 1F) {
            return sliderToSaved(saved);
        }
        return saved;
    }

    /** Repairs the zone values of a loaded config. Location values were always saved on the 0-1 scale. */
    static void repairZones(SensitivityConfiguration config) {
        if (config == null || config.getLocationSensitivities() == null) {
            return;
        }
        for (var location : config.getLocationSensitivities().values()) {
            if (location == null || location.getZoneSensitivities() == null) {
                continue;
            }
            for (var zone : location.getZoneSensitivities().values()) {
                if (zone != null) {
                    zone.setSensitivity(repair(zone.getSensitivity()));
                }
            }
        }
    }
}
