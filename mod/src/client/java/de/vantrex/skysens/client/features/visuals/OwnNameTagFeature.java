package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.EntityRenderFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.visuals.config.MiscVisualsAccordion;

/**
 * Shows the local player's own name tag in third person. Vanilla hides it because the player is the camera entity;
 * the mixin asks this feature. In first person the player is not rendered at all, so no name tag appears there.
 */
@SkySensFeature
public class OwnNameTagFeature implements EntityRenderFeature {

    private final MiscVisualsAccordion misc = SkysensConfig.getInstance().visualsCategory.misc;

    @Override
    public boolean showOwnNameTag() {
        return true;
    }

    @Override
    public boolean isActive() {
        return this.misc.ownNameTag;
    }
}
