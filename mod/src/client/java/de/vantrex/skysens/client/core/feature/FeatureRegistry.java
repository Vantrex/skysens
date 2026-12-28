package de.vantrex.skysens.client.core.feature;

import kotlin.collections.CollectionsKt;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

@Getter
public final class FeatureRegistry {

    private final List<HandledScreenFeature> handledScreenFeature = new ArrayList<>();
    private final List<LivingEntityFeature> livingEntityFeature = new ArrayList<>();
    private final List<EntityRenderFeature> entityRenderFeature = new ArrayList<>();
    private final List<HeldItemRenderFeature> heldItemRenderFeature = new ArrayList<>();
    private final List<CameraFeature> cameraFeature = new ArrayList<>();
    private final List<MouseFeature> mouseFeature = new ArrayList<>();
    private final List<ItemRightClickFeature> itemRightClickFeature = new ArrayList<>();
    private final List<BlockBreakFeature> blockBreakFeature = new ArrayList<>();
    private final List<AfterTickFeature> afterTickFeature = new ArrayList<>();
    private final List<GameMessageListeningFeature> gameMessageListeningFeatures = new ArrayList<>();
    private final List<RawGameMessageListeningFeature> rawGameMessageListeningFeatures = new ArrayList<>();
    private final List<HudRenderFeature> hudRenderFeature = new ArrayList<>();
    private final List<RawInputFeature> rawInputFeature = new ArrayList<>();
    private final List<FogFeature> fogFeature = new ArrayList<>();
    private final List<TooltipFeature> tooltipFeature = new ArrayList<>();
    private final List<ServerParticleFeature> serverParticleFeature = new ArrayList<>();
    private final List<WorldRenderFeature> worldRenderFeature = new ArrayList<>();

    public void register(Feature feature) {
        if (feature instanceof HandledScreenFeature handledScreenFeature) {
            this.handledScreenFeature.add(handledScreenFeature);
        }
        if (feature instanceof LivingEntityFeature livingEntityFeature) {
            this.livingEntityFeature.add(livingEntityFeature);
        }
        if (feature instanceof EntityRenderFeature entityRenderFeature) {
            this.entityRenderFeature.add(entityRenderFeature);
        }
        if (feature instanceof HeldItemRenderFeature heldItemRenderFeature) {
            this.heldItemRenderFeature.add(heldItemRenderFeature);
        }
        if (feature instanceof CameraFeature cameraFeature) {
            this.cameraFeature.add(cameraFeature);
        }
        if (feature instanceof MouseFeature mouseFeature) {
            this.mouseFeature.add(mouseFeature);
        }
        if (feature instanceof ItemRightClickFeature itemRightClickFeature) {
            this.itemRightClickFeature.add(itemRightClickFeature);
        }
        if (feature instanceof BlockBreakFeature blockBreakFeature) {
            this.blockBreakFeature.add(blockBreakFeature);
        }
        if (feature instanceof AfterTickFeature afterTickFeature) {
            this.afterTickFeature.add(afterTickFeature);
        }
        if (feature instanceof GameMessageListeningFeature gameMessageListeningFeature) {
            this.gameMessageListeningFeatures.add(gameMessageListeningFeature);
        }
        if (feature instanceof RawGameMessageListeningFeature rawGameMessageListeningFeature) {
            this.rawGameMessageListeningFeatures.add(rawGameMessageListeningFeature);
        }
        if (feature instanceof HudRenderFeature hudRenderFeature) {
            this.hudRenderFeature.add(hudRenderFeature);
        }
        if (feature instanceof RawInputFeature rawInputFeature) {
            this.rawInputFeature.add(rawInputFeature);
        }
        if (feature instanceof FogFeature fogFeature) {
            this.fogFeature.add(fogFeature);
        }
        if (feature instanceof TooltipFeature tooltipFeature) {
            this.tooltipFeature.add(tooltipFeature);
        }
        if (feature instanceof ServerParticleFeature serverParticleFeature) {
            this.serverParticleFeature.add(serverParticleFeature);
        }
        if (feature instanceof WorldRenderFeature worldRenderFeature) {
            this.worldRenderFeature.add(worldRenderFeature);
        }
        this.sort();
    }

    private void sort() {
        CollectionsKt.sortBy(this.handledScreenFeature, Feature::priority);
        CollectionsKt.sortBy(this.livingEntityFeature, Feature::priority);
        CollectionsKt.sortBy(this.entityRenderFeature, Feature::priority);
        CollectionsKt.sortBy(this.heldItemRenderFeature, Feature::priority);
        CollectionsKt.sortBy(this.cameraFeature, Feature::priority);
        CollectionsKt.sortBy(this.mouseFeature, Feature::priority);
        CollectionsKt.sortBy(this.itemRightClickFeature, Feature::priority);
        CollectionsKt.sortBy(this.afterTickFeature, Feature::priority);
        CollectionsKt.sortBy(this.gameMessageListeningFeatures, Feature::priority);
        CollectionsKt.sortBy(this.rawGameMessageListeningFeatures, Feature::priority);
        CollectionsKt.sortBy(this.hudRenderFeature, Feature::priority);
        CollectionsKt.sortBy(this.rawInputFeature, Feature::priority);
        CollectionsKt.sortBy(this.fogFeature, Feature::priority);
        CollectionsKt.sortBy(this.tooltipFeature, Feature::priority);
        CollectionsKt.sortBy(this.serverParticleFeature, Feature::priority);
        CollectionsKt.sortBy(this.worldRenderFeature, Feature::priority);
    }

}
