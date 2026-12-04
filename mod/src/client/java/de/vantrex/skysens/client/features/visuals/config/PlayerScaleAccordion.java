package de.vantrex.skysens.client.features.visuals.config;

import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import de.vantrex.skysens.client.config.annotation.ConfigShownWhen;
import de.vantrex.skysens.client.features.visuals.SharedPlayerScaleService;
import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class PlayerScaleAccordion {

    @ConfigOption(name = "Enabled", desc = "Enables player scaling")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = false;

    @ConfigOption(name = "Own scale", desc = "Scale of your own player model")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float selfScale = 1f;

    @ConfigOption(name = "Other players scale", desc = "Scale of other players")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float otherPlayersScale = 1f;

    @ConfigOption(name = "Scale name tags", desc = "Also scales the name tags of scaled players")
    @ConfigEditorBoolean
    @Expose
    public boolean scaleNameTags = false;

    /** Premium only (shown when the backend lists the player as premium). Persisted name, never rename. */
    @ConfigOption(name = "Share my scale", desc = "Premium: other SkySens players see you at your \"Own scale\". "
            + "Shared while player scaling is enabled; turn either off to stop sharing")
    @ConfigEditorBoolean
    @ConfigShownWhen(SharedPlayerScaleService.OwnPlayerPremium.class)
    @Expose
    public boolean shareOwnScale = true;

    /** Persisted name, never rename. */
    @ConfigOption(name = "Show shared scales of other players", desc = "Show premium SkySens players at the scale they share. They win "
            + "over \"Other players scale\". Works even when player scaling is off")
    @ConfigEditorBoolean
    @Expose
    public boolean showSharedScales = true;

    public void copyFrom(PlayerScaleAccordion other) {
        this.enabled = other.enabled;
        this.selfScale = other.selfScale;
        this.otherPlayersScale = other.otherPlayersScale;
        this.scaleNameTags = other.scaleNameTags;
        this.shareOwnScale = other.shareOwnScale;
        this.showSharedScales = other.showSharedScales;
    }

    public void clamp() {
        this.selfScale = Math.clamp(this.selfScale, 0.1f, 3f);
        this.otherPlayersScale = Math.clamp(this.otherPlayersScale, 0.1f, 3f);
    }

}
