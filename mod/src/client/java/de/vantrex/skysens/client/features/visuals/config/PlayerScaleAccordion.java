package de.vantrex.skysens.client.features.visuals.config;

import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import de.vantrex.skysens.client.config.annotation.ConfigShownWhen;
import de.vantrex.skysens.client.backend.PremiumStatus;
import com.google.gson.annotations.Expose;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class PlayerScaleAccordion {

    /** Limits of the final own size per axis (= the backend's limits for a shared shape). */
    public static final float MIN_FINAL_SCALE = PlayerScaleRequest.MIN_SCALE;
    public static final float MAX_FINAL_SCALE = PlayerScaleRequest.MAX_SCALE;

    @ConfigOption(name = "Enabled", desc = "Enables player scaling")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = false;

    @ConfigOption(name = "Own scale", desc = "Scale of your own player model. Multiplies \"Own X\", \"Own Y\" and "
            + "\"Own Z\"")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float selfScale = 1f;

    /** Persisted name, never rename. Width factor of the own model, on top of {@link #selfScale} (T058). */
    @ConfigOption(name = "Own X", desc = "Width (shoulder to shoulder) of your own player model, multiplied by "
            + "\"Own scale\"")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float selfScaleX = 1f;

    /** Persisted name, never rename. Height factor of the own model, on top of {@link #selfScale} (T058). */
    @ConfigOption(name = "Own Y", desc = "Height of your own player model, multiplied by \"Own scale\". Name tags "
            + "follow the height")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float selfScaleY = 1f;

    /** Persisted name, never rename. Depth factor of the own model, on top of {@link #selfScale} (T058). */
    @ConfigOption(name = "Own Z", desc = "Depth (front to back) of your own player model, multiplied by "
            + "\"Own scale\"")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float selfScaleZ = 1f;

    /** Persisted name, never rename (T066). */
    @ConfigOption(name = "Scale in inventory preview", desc = "Shows your own scale and shape on the player model in "
            + "the inventory. The model is shrunk so it always fits into the preview box")
    @ConfigEditorBoolean
    @Expose
    public boolean scaleInInventory = true;

    @ConfigOption(name = "Other players scale", desc = "Scale of other players")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 3f, minStep = 0.05f)
    @Expose
    public float otherPlayersScale = 1f;

    @ConfigOption(name = "Scale name tags", desc = "Also scales the name tags of scaled players")
    @ConfigEditorBoolean
    @Expose
    public boolean scaleNameTags = false;

    /** Premium only (hidden unless the backend said this account is premium, see {@link PremiumStatus}). Persisted name, never rename. */
    @ConfigOption(name = "Share my scale", desc = "Premium: other SkySens players see you at your own scale and shape "
            + "(\"Own scale\" times \"Own X/Y/Z\"). "
            + "Shared while player scaling is enabled; turn either off to stop sharing")
    @ConfigEditorBoolean
    @ConfigShownWhen(PremiumStatus.OwnPlayerPremium.class)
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
        this.selfScaleX = other.selfScaleX;
        this.selfScaleY = other.selfScaleY;
        this.selfScaleZ = other.selfScaleZ;
        this.scaleInInventory = other.scaleInInventory;
        this.otherPlayersScale = other.otherPlayersScale;
        this.scaleNameTags = other.scaleNameTags;
        this.shareOwnScale = other.shareOwnScale;
        this.showSharedScales = other.showSharedScales;
    }

    /** Final own width: "Own scale" times "Own X", clamped to the shareable range (T058). */
    public float ownX() {
        return ownAxis(this.selfScaleX);
    }

    /** Final own height: "Own scale" times "Own Y", clamped to the shareable range (T058). */
    public float ownY() {
        return ownAxis(this.selfScaleY);
    }

    /** Final own depth: "Own scale" times "Own Z", clamped to the shareable range (T058). */
    public float ownZ() {
        return ownAxis(this.selfScaleZ);
    }

    /**
     * The one place that limits the final own size per axis: to the range the backend accepts (0.1-3, as the
     * sliders), so the own render and the shared shape are always the same.
     */
    private float ownAxis(float axis) {
        return Math.clamp(this.selfScale * axis, MIN_FINAL_SCALE, MAX_FINAL_SCALE);
    }

    public void clamp() {
        this.selfScale = Math.clamp(this.selfScale, 0.1f, 3f);
        this.selfScaleX = Math.clamp(this.selfScaleX, 0.1f, 3f);
        this.selfScaleY = Math.clamp(this.selfScaleY, 0.1f, 3f);
        this.selfScaleZ = Math.clamp(this.selfScaleZ, 0.1f, 3f);
        this.otherPlayersScale = Math.clamp(this.otherPlayersScale, 0.1f, 3f);
    }

}
