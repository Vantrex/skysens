package de.vantrex.skysens.client.features.patchradar.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import de.vantrex.skysens.client.features.patchradar.PatchRadarFeature;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

/**
 * Patch radar options (T087, docs/architecture/patch-radar.md). The field names are persisted keys: never rename one.
 */
public class PatchRadarCategory {

    @ConfigOption(name = "Patch Radar Alerts", desc = "Tell me when the Hypixel Team posts new SkyBlock alpha or patch "
            + "notes, with the number of items they name and a link to the thread. Suggestions only: nothing is "
            + "bought or sold for you.")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = true;

    @ConfigOption(name = "Alpha Notes", desc = "Alert on notes from the SkyBlock Alpha Network forum (changes being "
            + "tested, not released yet)")
    @ConfigEditorBoolean
    @Expose
    public boolean alphaNotes = true;

    @ConfigOption(name = "Patch Notes", desc = "Alert on released SkyBlock patch notes")
    @ConfigEditorBoolean
    @Expose
    public boolean liveNotes = true;

    @ConfigOption(name = "Alert Style", desc = "Chat: a chat line with links. Title: a title on screen. Both: both")
    @ConfigEditorDropdown
    @Expose
    public PatchRadarAlertStyle alertStyle = PatchRadarAlertStyle.BOTH;

    @ConfigOption(name = "Open Patch Radar", desc = "The recent notes with the items they name and their current "
            + "prices, in the dashboard")
    @ConfigEditorButton(buttonText = "Open")
    public Runnable open = () -> PatchRadarFeature.openDashboard();
}
