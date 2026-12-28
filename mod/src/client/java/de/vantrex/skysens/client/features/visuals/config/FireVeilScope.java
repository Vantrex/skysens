package de.vantrex.skysens.client.features.visuals.config;

import lombok.RequiredArgsConstructor;

/** Where Fire Veil flames are hidden. Constant names are saved in the config, never rename them. */
@RequiredArgsConstructor
public enum FireVeilScope {

    KUUDRA("Only in Kuudra"),
    EVERYWHERE("Everywhere");

    private final String label;

    @Override
    public String toString() {
        return this.label;
    }

}
