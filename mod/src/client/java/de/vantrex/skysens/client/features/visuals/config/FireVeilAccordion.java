package de.vantrex.skysens.client.features.visuals.config;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.ChromaColour;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorColour;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

/** Hiding the flames of Fire Veil Wands and what is drawn instead. */
public class FireVeilAccordion {

    @ConfigOption(name = "Hide Own Flames", desc = "Hide the flames of your own Fire Veil Wand")
    @ConfigEditorBoolean
    @Expose
    public boolean hideOwn = false;

    @ConfigOption(name = "Hide Other Players' Flames", desc = "Hide the flames of other players' Fire Veil Wands. Flames that can't be matched to a player stay visible")
    @ConfigEditorBoolean
    @Expose
    public boolean hideOthers = false;

    @ConfigOption(name = "Replacement", desc = "Shown around a player instead of their hidden flames, for as long as the veil lasts. Try it in singleplayer with /skysens fireveil test")
    @ConfigEditorDropdown
    @Expose
    public FireVeilStyle style = FireVeilStyle.NONE;

    @ConfigOption(name = "Colour", desc = "Colour of the replacement. The alpha sets how strong it is, except for Coloured Dust. Soul Flames keep their own colour")
    @ConfigEditorColour
    @Expose
    public ChromaColour colour = defaultColour();

    @ConfigOption(name = "Where", desc = "Hide the flames only in Kuudra or everywhere")
    @ConfigEditorDropdown
    @Expose
    public FireVeilScope scope = FireVeilScope.KUUDRA;

    private static ChromaColour defaultColour() {
        return ChromaColour.fromStaticRGB(255, 122, 40, 255);
    }

    public void copyFrom(FireVeilAccordion other) {
        this.hideOwn = other.hideOwn;
        this.hideOthers = other.hideOthers;
        this.style = other.style;
        this.colour = other.colour;
        this.scope = other.scope;
    }

    public void clamp() {
        if (this.style == null) {
            this.style = FireVeilStyle.NONE;
        }
        if (this.colour == null) {
            this.colour = defaultColour();
        }
        if (this.scope == null) {
            this.scope = FireVeilScope.KUUDRA;
        }
    }

}
