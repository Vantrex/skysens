package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.DroppedItemScaleAccordion;
import de.vantrex.skysens.client.features.visuals.config.NpcScaleAccordion;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.entity.EntityClassifier;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Scales players, NPCs, villagers and dropped items. The own player can have a per-axis shape ("Own scale" times
 * "Own X/Y/Z", T058). Players who share their shape (premium, {@link SharedPlayerScaleService}) are shown with it.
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
            // the height; width and depth follow in multiplyModelShape
            case LOCAL_PLAYER -> this.playerScale.enabled ? this.playerScale.ownY() : 1f;
            case OTHER_PLAYER -> {
                // a premium player's shared shape wins over the local "Other players scale", even with scaling off
                final PlayerShape shared = this.sharedShape(entity);
                yield shared != null ? shared.y() : this.playerScale.enabled ? this.playerScale.otherPlayersScale : 1f;
            }
            case NPC -> this.npcScale.enabled && EntityClassifier.npcScalingAllowed() ? this.npcScale.npcScale : 1f;
            case VILLAGER ->
                    this.npcScale.enabled && EntityClassifier.npcScalingAllowed() ? this.npcScale.villagerScale : 1f;
            case ITEM -> this.itemScale.enabled ? this.itemScale.scale : 1f;
            default -> 1f;
        };
    }

    @Override
    public void multiplyModelShape(Entity entity, EntityClassifier.Kind kind, Vector3f shape) {
        switch (kind) {
            case LOCAL_PLAYER -> {
                if (this.playerScale.enabled) {
                    final float y = this.playerScale.ownY();
                    shape.mul(this.playerScale.ownX() / y, 1f, this.playerScale.ownZ() / y);
                }
            }
            case OTHER_PLAYER -> {
                final PlayerShape shared = this.sharedShape(entity);
                if (shared != null) {
                    shape.mul(shared.x() / shared.y(), 1f, shared.z() / shared.y());
                }
            }
            default -> {
            }
        }
    }

    @Override
    public boolean scaleNameTag(Entity entity, EntityClassifier.Kind kind) {
        return this.playerScale.scaleNameTags && (this.playerScale.enabled
                || kind == EntityClassifier.Kind.OTHER_PLAYER && this.sharedShape(entity) != null);
    }

    /** The shared shape of a player, or null (none, or "Show shared scales" off). One map lookup. */
    private @Nullable PlayerShape sharedShape(Entity entity) {
        return this.playerScale.showSharedScales ? this.sharedScales.shapeOf(entity.getUUID()) : null;
    }

    @Override
    public boolean isActive() {
        return this.playerScale.enabled || this.npcScale.enabled || this.itemScale.enabled
                || this.playerScale.showSharedScales && this.sharedScales.hasScales();
    }
}
