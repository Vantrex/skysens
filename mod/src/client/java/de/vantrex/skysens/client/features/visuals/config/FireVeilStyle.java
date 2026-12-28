package de.vantrex.skysens.client.features.visuals.config;

import lombok.RequiredArgsConstructor;

/** What is shown instead of hidden Fire Veil flames. Constant names are saved in the config, never rename them. */
@RequiredArgsConstructor
public enum FireVeilStyle {

    NONE("None"),
    SOUL_FLAMES("Soul Flames"),
    DUST("Coloured Dust"),
    RING("Glowing Ring"),
    WALL("Energy Wall"),
    RUNES("Rune Circle"),
    VORTEX("Vortex");

    private final String label;

    /** Whether this style draws its own shape, instead of nothing or other particles. */
    public boolean isDrawn() {
        return this != NONE && this != SOUL_FLAMES && this != DUST;
    }

    @Override
    public String toString() {
        return this.label;
    }

}
