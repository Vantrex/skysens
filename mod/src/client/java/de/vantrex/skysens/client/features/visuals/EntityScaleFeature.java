package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.DroppedItemScaleAccordion;
import de.vantrex.skysens.client.features.visuals.config.NpcScaleAccordion;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.entity.EntityClassifier;
import net.minecraft.world.entity.Entity;

/**
 * Scales players, NPCs, villagers and dropped items. Players who share their scale (premium,
 * {@link SharedPlayerScaleService}) are shown at that scale.
 * <p>
 * Known limitations: NPC name holograms (separate armor stands) are not moved, culling uses the vanilla
 * bounding box (large entities may pop at screen edges), and fire overlay / leash points stay vanilla.
 */
@SkySensFeature
public class EntityScaleFeature implements EntityRenderFeature {

    private final PlayerScaleAccordion playerScale = SkysensConfig.getInstance().visualsCategory.playerScale;
    private final NpcScaleAccordion npcScale = SkysensConfig.getInstance().visualsCategory.npcScale;
    private final DroppedItemScaleAccordion itemScale = SkysensConfig.getInstance().visualsCategory.itemScale;
    private final SharedPlayerScaleService sharedScales = SharedPlayerScaleService.getInstance();

    @Override
    public float getModelScale(Entity entity, EntityClassifier.Kind kind) {
        return switch (kind) {
            case LOCAL_PLAYER -> this.playerScale.enabled ? this.playerScale.selfScale : 1f;
            case OTHER_PLAYER -> {
                // a premium player's shared scale wins over the local "Other players scale", even with scaling off
                final float shared = this.sharedScale(entity);
                yield !Float.isNaN(shared) ? shared : this.playerScale.enabled ? this.playerScale.otherPlayersScale : 1f;
            }
            case NPC -> this.npcScale.enabled && EntityClassifier.npcScalingAllowed() ? this.npcScale.npcScale : 1f;
            case VILLAGER ->
                    this.npcScale.enabled && EntityClassifier.npcScalingAllowed() ? this.npcScale.villagerScale : 1f;
            case ITEM -> this.itemScale.enabled ? this.itemScale.scale : 1f;
            default -> 1f;
        };
    }

    @Override
    public boolean scaleNameTag(Entity entity, EntityClassifier.Kind kind) {
        return this.playerScale.scaleNameTags && (this.playerScale.enabled
                || kind == EntityClassifier.Kind.OTHER_PLAYER && !Float.isNaN(this.sharedScale(entity)));
    }

    /** The shared scale of a player, or NaN (none, or "Show shared scales" off). One map lookup. */
    private float sharedScale(Entity entity) {
        return this.playerScale.showSharedScales ? this.sharedScales.scaleOf(entity.getUUID())
                : SharedPlayerScaleService.NONE;
    }

    @Override
    public boolean isActive() {
        return this.playerScale.enabled || this.npcScale.enabled || this.itemScale.enabled
                || this.playerScale.showSharedScales && this.sharedScales.hasScales();
    }
}
