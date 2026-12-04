package de.vantrex.skysens.client.features.visuals.config;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class MiscVisualsAccordion {

    @ConfigOption(name = "Hide other players", desc = "Hides all other players (NPCs stay visible)")
    @ConfigEditorBoolean
    @Expose
    public boolean hideOtherPlayers = false;

    @ConfigOption(name = "Disable selfie camera", desc = "Skips the front facing third person camera when cycling perspectives")
    @ConfigEditorBoolean
    @Expose
    public boolean disableSelfieCam = false;

    @ConfigOption(name = "Third person crosshair", desc = "Shows the crosshair in third person. The crosshair is drawn at the screen center while the hit result is traced from your eyes.")
    @ConfigEditorBoolean
    @Expose
    public boolean thirdPersonCrosshair = false;

    @ConfigOption(name = "Own name tag in third person", desc = "Shows your own name tag above your head in third person, like other players see it. It stays hidden in first person. Turn this off if another mod already shows your name tag.")
    @ConfigEditorBoolean
    @Expose
    public boolean ownNameTag = true;

    public void copyFrom(MiscVisualsAccordion other) {
        this.hideOtherPlayers = other.hideOtherPlayers;
        this.disableSelfieCam = other.disableSelfieCam;
        this.thirdPersonCrosshair = other.thirdPersonCrosshair;
        this.ownNameTag = other.ownNameTag;
    }

    public void clamp() {
    }

}
