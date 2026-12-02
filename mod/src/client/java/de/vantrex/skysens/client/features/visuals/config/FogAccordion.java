package de.vantrex.skysens.client.features.visuals.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfigEditorMultiSelect;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import io.github.notenoughupdates.moulconfig.ChromaColour;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorColour;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

import java.util.ArrayList;
import java.util.List;

/** Custom fog: a dense, flat coloured fog close to the player. Render-side only. */
public class FogAccordion {

    public static final float MAX_DISTANCE = 512f;

    @ConfigOption(name = "Custom Fog", desc = "Replace the normal fog with a dense fog in your own colour, so the world fades into it after a few dozen blocks. Only changes how the world is drawn. Fog under water, in lava, in powder snow and with blindness or darkness stays vanilla. Beacon beams and outline boxes far away fade into the fog as well")
    @ConfigEditorBoolean
    @Expose
    public boolean enabled = false;

    @ConfigOption(name = "Fog Colour", desc = "Colour of the fog. The alpha sets how strongly the fog covers the world. A hidden sky always takes the full colour, so with a low alpha turn off \"Hide Sun, Moon and Stars\" to keep the sky matching the terrain")
    @ConfigEditorColour
    @Expose
    public ChromaColour colour = ChromaColour.fromStaticRGB(204, 204, 204, 255);

    @ConfigOption(name = "Start Distance", desc = "Distance in blocks where the fog begins")
    @ConfigEditorSlider(minValue = 0f, maxValue = 256f, minStep = 1f)
    @Expose
    public float startDistance = 5f;

    @ConfigOption(name = "End Distance", desc = "Distance in blocks where everything is fully covered by the fog. Always at least one block past the start")
    @ConfigEditorSlider(minValue = 1f, maxValue = MAX_DISTANCE, minStep = 1f)
    @Expose
    public float endDistance = 50f;

    @ConfigOption(name = "World Tint", desc = "Mixes the fog colour with the colour the world's own fog would have, so the fog gets darker at night and takes on biome and weather colours. 0 keeps exactly your colour")
    @ConfigEditorSlider(minValue = 0f, maxValue = 100f, minStep = 1f)
    @Expose
    public float worldTint = 0f;

    @ConfigOption(name = "Drifting Fog", desc = "The fog slowly moves closer and further away, by up to this many percent of the end distance")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    @Expose
    public float drift = 0f;

    @ConfigOption(name = "Thicker in Rain", desc = "Pulls the fog closer by up to this many percent while it rains")
    @ConfigEditorSlider(minValue = 0f, maxValue = 100f, minStep = 1f)
    @Expose
    public float rainDensity = 0f;

    @ConfigOption(name = "Fade Time", desc = "Seconds the fog takes to fade in and out when it turns on or off, for example with the keybind or when changing island. 0 switches instantly")
    @ConfigEditorSlider(minValue = 0f, maxValue = 3f, minStep = 0.1f)
    @Expose
    public float fadeSeconds = 1f;

    @ConfigOption(name = "Tint Sky", desc = "The sky and the clouds take the fog colour, so the horizon blends into the fog. While \"Hide Sun, Moon and Stars\" is on, the sky is the fog colour either way and this only changes the clouds")
    @ConfigEditorBoolean
    @Expose
    public boolean tintSky = true;

    @ConfigOption(name = "Hide Sun, Moon and Stars", desc = "Don't draw the sky at all, so it is only the fog colour, also with \"Tint Sky\" off. Hides the sun, moon, stars and sunrise. Turn both off to keep the normal sky")
    @ConfigEditorBoolean
    @Expose
    public boolean hideSky = true;

    @ConfigOption(name = "Skip Hidden World", desc = "Don't draw terrain, entities and block entities that the fog covers completely, which raises your FPS. Only applies while the fog colour is fully opaque and the fade is done")
    @ConfigEditorBoolean
    @Expose
    public boolean cullHidden = true;

    @ConfigOption(name = "Where", desc = "Draw the fog only on SkyBlock or everywhere")
    @ConfigEditorDropdown
    @Expose
    public FogScope scope = FogScope.SKYBLOCK;

    @ConfigOption(name = "Islands", desc = "Only draw the fog on these SkyBlock islands. Nothing checked means every island. Ignored off SkyBlock")
    @ConfigEditorMultiSelect
    @Expose
    public List<SkyblockLocationEnum> islands = new ArrayList<>();

    /** The end distance actually used: at least one block past the start, so the fog never divides by zero. */
    public float effectiveEndDistance() {
        return Math.max(this.endDistance, this.startDistance + 1f);
    }

    public void copyFrom(FogAccordion other) {
        this.enabled = other.enabled;
        this.colour = other.colour;
        this.startDistance = other.startDistance;
        this.endDistance = other.endDistance;
        this.worldTint = other.worldTint;
        this.drift = other.drift;
        this.rainDensity = other.rainDensity;
        this.fadeSeconds = other.fadeSeconds;
        this.tintSky = other.tintSky;
        this.hideSky = other.hideSky;
        this.cullHidden = other.cullHidden;
        this.scope = other.scope;
        this.islands = new ArrayList<>(other.islands);
    }

    public void clamp() {
        this.startDistance = Math.clamp(this.startDistance, 0f, 256f);
        this.endDistance = Math.clamp(this.endDistance, 1f, MAX_DISTANCE);
        this.worldTint = Math.clamp(this.worldTint, 0f, 100f);
        this.drift = Math.clamp(this.drift, 0f, 30f);
        this.rainDensity = Math.clamp(this.rainDensity, 0f, 100f);
        this.fadeSeconds = Math.clamp(this.fadeSeconds, 0f, 3f);
        if (this.colour == null) {
            this.colour = ChromaColour.fromStaticRGB(204, 204, 204, 255);
        }
        if (this.scope == null) {
            this.scope = FogScope.SKYBLOCK;
        }
        if (this.islands == null) {
            this.islands = new ArrayList<>();
        }
        this.islands.removeIf(java.util.Objects::isNull);
    }

}
