package de.vantrex.skysens.client.features.dungeon.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class LastRoomAlertAccordion {

    @ConfigOption(name = "Enabled", desc = "In the Catacombs, show \"Last Room!\" when you enter the room next to the blood door, while blood isn't open yet. Uses the dungeon map, once per room and run")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = true;

    @ConfigOption(name = "Play Sound", desc = "Play a short sound with the title")
    @ConfigEditorBoolean
    @Expose
    public boolean playSound = true;

}
