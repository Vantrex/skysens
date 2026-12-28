package de.vantrex.skysens.client.features.visuals.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfigPreview;
import de.vantrex.skysens.client.features.visuals.preview.HeldItemPreview;
import de.vantrex.skysens.client.features.visuals.preview.ScalePreview;
import io.github.notenoughupdates.moulconfig.annotations.Accordion;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class VisualsCategory {

    @ConfigOption(name = "Player Scale", desc = "Scale yourself and other players")
    @Accordion
    @ConfigPreview(ScalePreview.class)
    @Expose
    public PlayerScaleAccordion playerScale = new PlayerScaleAccordion();

    @ConfigOption(name = "NPC Scale", desc = "Scale SkyBlock NPCs and villagers")
    @Accordion
    @Expose
    public NpcScaleAccordion npcScale = new NpcScaleAccordion();

    @ConfigOption(name = "Dropped Item Scale", desc = "Scale items lying on the ground")
    @Accordion
    @Expose
    public DroppedItemScaleAccordion itemScale = new DroppedItemScaleAccordion();

    @ConfigOption(name = "Held Item", desc = "Offset, rotate and scale the first person held item")
    @Accordion
    @ConfigPreview(HeldItemPreview.class)
    @Expose
    public HeldItemAccordion heldItem = new HeldItemAccordion();

    @ConfigOption(name = "Misc", desc = "Player visibility, camera and crosshair options")
    @Accordion
    @Expose
    public MiscVisualsAccordion misc = new MiscVisualsAccordion();

    @ConfigOption(name = "Swing Animation", desc = "Swing animation speed and visibility")
    @Accordion
    @Expose
    public SwingAnimationAccordion swingAnimation = new SwingAnimationAccordion();

    @ConfigOption(name = "Fog", desc = "A dense custom fog in your own colour, like a foggy day")
    @Accordion
    @Expose
    public FogAccordion fog = new FogAccordion();

    @ConfigOption(name = "Fire Veil", desc = "Hide the flames of Fire Veil Wands and draw something nicer instead")
    @Accordion
    @Expose
    public FireVeilAccordion fireVeil = new FireVeilAccordion();

    public void copyFrom(VisualsCategory other) {
        this.playerScale.copyFrom(other.playerScale);
        this.npcScale.copyFrom(other.npcScale);
        this.itemScale.copyFrom(other.itemScale);
        this.heldItem.copyFrom(other.heldItem);
        this.misc.copyFrom(other.misc);
        this.swingAnimation.copyFrom(other.swingAnimation);
        this.fog.copyFrom(other.fog);
        this.fireVeil.copyFrom(other.fireVeil);
    }

    public void clamp() {
        this.playerScale.clamp();
        this.npcScale.clamp();
        this.itemScale.clamp();
        this.heldItem.clamp();
        this.misc.clamp();
        this.swingAnimation.clamp();
        this.fog.clamp();
        this.fireVeil.clamp();
    }

}
