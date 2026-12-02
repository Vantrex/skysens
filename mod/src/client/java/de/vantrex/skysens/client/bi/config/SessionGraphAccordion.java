package de.vantrex.skysens.client.bi.config;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

/**
 * The live session graph HUD ({@code biCategory.sessionGraph}). Field names are JSON keys and persisted names, never
 * rename them. Position and scale are set in the HUD editor ({@code /skysens hud}).
 */
public class SessionGraphAccordion {

    @ConfigOption(name = "Session Graph", desc = "A small graph of this session's profit (and purse) with profit per "
            + "active hour. Counted on this PC, so it also works with BI off or the backend down. Move and scale it "
            + "with /skysens hud")
    @ConfigEditorBoolean
    @Expose
    public boolean enabled = false;

    @ConfigOption(name = "Show Purse", desc = "A second graph below with your purse (read from the sidebar about "
            + "once a minute)")
    @ConfigEditorBoolean
    @Expose
    public boolean showPurse = true;

    /** Left edge in percent of the screen width. */
    @Expose
    public float x = 1f;

    /** Top edge in percent of the screen height. */
    @Expose
    public float y = 12f;

    @Expose
    public float scale = 1f;
}
