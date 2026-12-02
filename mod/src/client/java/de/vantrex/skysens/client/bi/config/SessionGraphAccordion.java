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

    /**
     * False until the player moves it in the HUD editor: then it sits in the top right corner, its right edge on the
     * screen edge, clear of the other SkySens HUDs (all on the left or at the bottom). True: {@link #x}/{@link #y}.
     */
    @Expose
    public boolean moved = false;

    /** Left edge in percent of the screen width (only when {@link #moved}). */
    @Expose
    public float x = 1f;

    /** Top edge in percent of the screen height (only when {@link #moved}). */
    @Expose
    public float y = 1f;

    @Expose
    public float scale = 1f;
}
