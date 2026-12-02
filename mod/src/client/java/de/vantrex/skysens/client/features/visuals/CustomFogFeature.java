package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.FogFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.visuals.config.FogAccordion;
import de.vantrex.skysens.client.features.visuals.config.FogScope;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import net.minecraft.client.renderer.fog.FogData;

/**
 * Custom fog (Visuals → Fog): overrides the atmospheric fog distances and colour of the current frame, and optionally
 * the sky. Render-side only: it changes the {@link FogData} the renderer just computed and nothing else (no options,
 * no camera, no player state, no packets).
 * <p>
 * All override values are computed here, in {@link #atmosphericFog$Tail}, so other render tweaks (e.g. keeping beams
 * unfogged) can reuse them later.
 */
@SkySensFeature
public class CustomFogFeature implements FogFeature {

    private final FogAccordion config = SkysensConfig.getInstance().visualsCategory.fog;

    /** The fog data of the last frame this feature overrode, to tell {@link #hideSky} whether that frame is ours. */
    private FogData lastOverridden;

    @Override
    public void atmosphericFog$Tail(FogData data) {
        final float start = this.config.startDistance;
        final float end = this.config.effectiveEndDistance();
        data.environmentalStart = start;
        data.environmentalEnd = end;

        final int argb = this.config.colour.getEffectiveColourRGB();
        data.color.set(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f,
                ((argb >>> 24) & 0xFF) / 255f);

        if (this.config.tintSky) {
            // The sky disc is fogged from 0 to skyEnd: 0 makes it the fog colour everywhere. Clouds fade out like terrain.
            data.skyEnd = 0f;
            data.cloudEnd = end;
        }
        this.lastOverridden = data;
    }

    @Override
    public boolean hideSky(FogData data) {
        // Only for frames whose atmospheric fog this feature set: under water etc. the sky stays vanilla.
        return this.config.hideSky && data != null && data == this.lastOverridden;
    }

    @Override
    public boolean isActive() {
        if (!this.config.enabled) {
            return false;
        }
        final boolean onSkyBlock = SkysensClient.getInstance().isOnSkyBlock();
        if (!onSkyBlock) {
            return this.config.scope == FogScope.EVERYWHERE;
        }
        if (this.config.islands.isEmpty()) {
            return true;
        }
        final SkyblockLocationEnum island = LocationService.getInstance().getCurrentLocation();
        return island != null && this.config.islands.contains(island);
    }

}
