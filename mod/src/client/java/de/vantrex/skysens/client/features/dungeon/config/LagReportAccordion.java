package de.vantrex.skysens.client.features.dungeon.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class LagReportAccordion {

    @ConfigOption(name = "Enabled", desc = "After a dungeon or Kuudra run, report the time lost to server lag, e.g. \"Lost 4.3s due to lag. Time without lag: 5m58s. Lag in ticks: 86\"")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = false;

    @ConfigOption(name = "Send to Party Chat", desc = "Post the report in party chat while you are in a party. Off, or without a party, it is only shown to you")
    @ConfigEditorBoolean
    @Expose
    public boolean partyChat = true;

    @ConfigOption(name = "Minimum Lost Time (seconds)", desc = "Only report runs that lost at least this much time to lag")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 0.5f)
    @Expose
    public float minimumLostSeconds = 1f;

    @ConfigOption(name = "Delay (seconds)", desc = "Wait this long after the run ends, so the report comes after the end-of-run messages")
    @ConfigEditorSlider(minValue = 0f, maxValue = 10f, minStep = 0.5f)
    @Expose
    public float delaySeconds = 2f;

}
