package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.FogCulling;
import de.vantrex.skysens.client.core.feature.FogFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.visuals.config.FogAccordion;
import de.vantrex.skysens.client.features.visuals.config.FogScope;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import org.joml.Vector4f;

/**
 * Custom fog (Visuals → Fog): overrides the atmospheric fog distances and colour of the current frame, and optionally
 * the sky. It blends in and out from the vanilla values over a configurable time, can mix in the world's own fog
 * colour, drift and thicken in rain. When the fog colour is fully opaque and the fade is done, it also reports the
 * distance beyond which everything is hidden ({@link #cullDistance()}), so terrain, entities and block entities there
 * are not drawn.
 * <p>
 * Render-side only: it changes the {@link FogData} the renderer just computed and asks the renderer to skip invisible
 * work (no options, no camera, no player state, no packets). Everything per frame is primitive math.
 */
@SkySensFeature
public class CustomFogFeature implements FogFeature {

    /** Longest frame time that advances the fade, so a lag spike doesn't skip it. */
    private static final float MAX_DELTA_SECONDS = 0.25f;
    /** After this long without a frame the fade snaps to its target instead of animating from a stale value. */
    private static final float STALE_SECONDS = 0.5f;

    private final FogAccordion config = SkysensConfig.getInstance().visualsCategory.fog;
    private final long clockBase = System.nanoTime();

    /** The fog data of the last frame this feature overrode, to tell whether a frame is ours. */
    private FogData lastOverridden;
    /** 0 (vanilla fog) to 1 (custom fog), advanced by real time. */
    private float blend;
    private long lastAdvanceNanos = System.nanoTime();
    /**
     * See {@link #cullDistance()}; set once per frame in {@link #fogComputed}. Volatile: the terrain graph reads it
     * from its update thread.
     */
    private volatile float cullDistance = -1f;
    /** The largest end distance this frame's fog can reach, set in {@link #atmosphericFog$Tail}. */
    private float maxEnd;
    /** The terrain cull radius in chunks last applied to the occlusion graph, -1 for no culling. */
    private int appliedChunkRadius = -1;

    @Override
    public void atmosphericFog$Tail(FogData data, float rainLevel) {
        this.advance();
        final float s = smoothstep(this.blend);

        // Vanilla values, as just computed.
        final float vanillaStart = data.environmentalStart;
        final float vanillaEnd = data.environmentalEnd;
        final float vanillaSkyEnd = data.skyEnd;
        final float vanillaCloudEnd = data.cloudEnd;
        final Vector4f color = data.color;
        final float vr = color.x;
        final float vg = color.y;
        final float vb = color.z;
        final float va = color.w;

        // Custom distances: rain pulls them closer, drift moves them in and out.
        final float rain = Math.clamp(rainLevel, 0f, 1f) * this.config.rainDensity / 100f;
        final float rainFactor = 1f - rain;
        final float rainStart = this.config.startDistance * rainFactor;
        final float rainEnd = Math.max(this.config.effectiveEndDistance() * rainFactor, rainStart + 1f);
        final float driftAmount = this.config.drift / 100f;
        float driftFactor = 1f;
        if (driftAmount > 0f) {
            final double t = (System.nanoTime() - this.clockBase) / 1.0e9;
            driftFactor += (float) (0.6 * Math.sin(t * 0.37) + 0.4 * Math.sin(t * 0.83 + 1.3)) * driftAmount;
        }
        final float customStart = rainStart * driftFactor;
        final float customEnd = Math.max(rainEnd * driftFactor, customStart + 1f);
        this.maxEnd = rainEnd * (1f + driftAmount);

        // Custom colour, optionally mixed towards the vanilla one.
        final int argb = this.config.colour.getEffectiveColourRGB();
        final float tint = this.config.worldTint / 100f;
        final float cr = lerp(((argb >> 16) & 0xFF) / 255f, vr, tint);
        final float cg = lerp(((argb >> 8) & 0xFF) / 255f, vg, tint);
        final float cb = lerp((argb & 0xFF) / 255f, vb, tint);
        final float ca = ((argb >>> 24) & 0xFF) / 255f;

        data.environmentalStart = lerp(vanillaStart, customStart, s);
        data.environmentalEnd = lerp(vanillaEnd, customEnd, s);
        color.set(lerp(vr, cr, s), lerp(vg, cg, s), lerp(vb, cb, s), lerp(va, ca, s));

        if (this.config.tintSky) {
            // The sky disc is fogged from 0 to skyEnd: 0 makes it the fog colour everywhere. Clouds fade out like terrain.
            data.skyEnd = lerp(vanillaSkyEnd, 0f, s);
            data.cloudEnd = lerp(vanillaCloudEnd, customEnd, s);
        }
        this.lastOverridden = data;
    }

    @Override
    public void fogComputed(FogData data) {
        this.advance();
        float cull = -1f;
        if (data != null && data == this.lastOverridden && this.config.cullHidden && this.wanted() && this.blend >= 1f
                && ((this.config.colour.getEffectiveColourRGB() >>> 24) & 0xFF) == 255) {
            cull = this.maxEnd;
        }
        this.cullDistance = cull;

        // The terrain graph is cached: rebuild it (cheap, no chunk meshes) when the radius it should use changes.
        final int radius = cull < 0f ? -1 : FogCulling.chunkRadius(cull);
        if (radius != this.appliedChunkRadius) {
            this.appliedChunkRadius = radius;
            final Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.levelRenderer != null) {
                minecraft.levelRenderer.sectionOcclusionGraph().invalidate();
            }
        }
    }

    @Override
    public boolean hideSky(FogData data) {
        // Only for frames whose atmospheric fog this feature set and once fully faded in: under water etc. the sky stays vanilla.
        return this.config.hideSky && this.blend >= 1f && data != null && data == this.lastOverridden;
    }

    /** A plain field read: it is asked once per entity. */
    @Override
    public float cullDistance() {
        return this.cullDistance;
    }

    /** Active while the fog is wanted here or still fading out. */
    @Override
    public boolean isActive() {
        return this.wanted() || this.blend > 0f;
    }

    /** Whether the config wants the fog right now (enabled, and in scope for the current place). */
    private boolean wanted() {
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

    /** Moves {@link #blend} towards its target by the real time since the last call. */
    private void advance() {
        final long now = System.nanoTime();
        final float elapsed = (now - this.lastAdvanceNanos) / 1.0e9f;
        this.lastAdvanceNanos = now;
        final float target = this.wanted() ? 1f : 0f;
        final float fade = this.config.fadeSeconds;
        if (fade <= 0f || elapsed > STALE_SECONDS) {
            this.blend = target;
            return;
        }
        final float step = Math.min(elapsed, MAX_DELTA_SECONDS) / fade;
        this.blend = target > this.blend ? Math.min(target, this.blend + step) : Math.max(target, this.blend - step);
    }

    private static float smoothstep(float x) {
        return x * x * (3f - 2f * x);
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

}
