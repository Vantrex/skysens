package de.vantrex.skysens.client.features.visuals.config;

import lombok.RequiredArgsConstructor;

/** Where the custom fog is drawn. Constant names are saved in the config, never rename them. */
@RequiredArgsConstructor
public enum FogScope {

    SKYBLOCK("Only on SkyBlock"),
    EVERYWHERE("Everywhere");

    private final String label;

    @Override
    public String toString() {
        return this.label;
    }

}
