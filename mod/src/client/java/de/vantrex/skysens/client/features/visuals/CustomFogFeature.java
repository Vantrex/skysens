package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.FogCulling;
import de.vantrex.skysens.client.core.feature.FogFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.visuals.config.FogAccordion;
import de.vantrex.skysens.client.features.visuals.config.FogScope;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector4f;

/**
 * Custom fog (Visuals → Fog): overrides the atmospheric fog distances and colour of the current frame, and optionally
 * the sky. It blends in and out from the vanilla values over a configurable time, can mix in the world's own fog
 * colour, drift, thicken in rain and underground, and blend to a night colour. "Moist Air" adds a haze right in front
 * of the camera plus client-side mist and drip particles, spawned once per client tick ({@link #afterTick()}). When the
 * applied fog colour is fully opaque and the fade is done, it also reports the distance beyond which everything is
 * hidden ({@link #cullDistance()}), so terrain, entities and block entities there are not drawn.
 * <p>
 * Render-side only: it changes the {@link FogData} the renderer just computed and asks the renderer to skip invisible
 * work (no options, no camera, no player state, no packets); the particles are client-side and purely visual.
 * Everything per frame is primitive math.
 */
@SkySensFeature
public class CustomFogFeature implements FogFeature, AfterTickFeature {

    /** Longest frame time that advances the fade, so a lag spike doesn't skip it. */
    private static final float MAX_DELTA_SECONDS = 0.25f;
    /** After this long without a frame the fade snaps to its target instead of animating from a stale value. */
    private static final float STALE_SECONDS = 0.5f;
    /** Length of a Minecraft day in ticks. */
    private static final long DAY_TICKS = 24000L;
    /** Seconds the underground density needs to travel from 0 to 1. */
    private static final float CAVE_EASE_SECONDS = 1.5f;
    /** How often the level's clock is read again (it allocates); in between the time is extrapolated. */
    private static final long CLOCK_RESAMPLE_NANOS = 500_000_000L;
    /** Most particles spawned by one tick, mist and drips together. */
    private static final int MAX_PARTICLES_PER_TICK = 12;

    private final FogAccordion config = SkysensConfig.getInstance().visualsCategory.fog;
    private final long clockBase = System.nanoTime();

    /** The fog data of the last frame this feature overrode, to tell whether a frame is ours. */
    private FogData lastOverridden;
    /** Whether the last frame's fog was this feature's (not under water, in lava, blindness...), set in {@link #fogComputed}. */
    private boolean ownFrame;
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
    /** The alpha (0 to 1) of the colour applied last frame, after the day/night blend and before the fade. */
    private float appliedAlpha;
    /** 0 (sky light) to 1 (no sky light) at the camera, eased in real time. */
    private float cave;
    private long lastCaveNanos = System.nanoTime();
    /** The level's clock in ticks at {@link #clockSampleNanos}. */
    private long clockSample;
    private long clockSampleNanos;
    private boolean clockSampled;
    /** The terrain cull radius in chunks last applied to the occlusion graph, -1 for no culling. */
    private int appliedChunkRadius = -1;
    private final BlockPos.MutableBlockPos particlePos = new BlockPos.MutableBlockPos();
    private final RandomSource random = RandomSource.create();

    @Override
    public void atmosphericFog$Tail(FogData data, ClientLevel level, Camera camera, float rainLevel) {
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

        // Custom distances: rain and darkness pull them closer, drift moves them in and out.
        final float rain = Math.clamp(rainLevel, 0f, 1f) * this.config.rainDensity / 100f;
        final float underground = this.config.caveDensity > 0f ? this.advanceCave(level, camera) * this.config.caveDensity / 100f : 0f;
        final float rainFactor = (1f - rain) * (1f - underground);
        final float rainStart = this.config.startDistance * rainFactor;
        final float rainEnd = Math.max(this.config.effectiveEndDistance() * rainFactor, rainStart + 1f);
        final float driftAmount = this.config.drift / 100f;
        float driftFactor = 1f;
        if (driftAmount > 0f) {
            final double t = (System.nanoTime() - this.clockBase) / 1.0e9;
            driftFactor += (float) (0.6 * Math.sin(t * 0.37) + 0.4 * Math.sin(t * 0.83 + 1.3)) * driftAmount;
        }
        float customStart = rainStart * driftFactor;
        final float customEnd = Math.max(rainEnd * driftFactor, customStart + 1f);
        final float haze = this.config.moistAir ? this.config.moistHaze / 100f * s : 0f;
        if (haze > 0f) {
            // The fog line passes through (0, haze) and (end, 1): things right at the camera are already partly fogged.
            customStart = -haze * customEnd / (1f - haze);
        }
        // The haze only moves the start, so it doesn't change how far the fog reaches.
        this.maxEnd = rainEnd * (1f + driftAmount);

        // Custom colour: day colour blended to the night colour, then optionally mixed towards the vanilla one.
        final int argb = this.config.colour.getEffectiveColourRGB();
        float dr = ((argb >> 16) & 0xFF) / 255f;
        float dg = ((argb >> 8) & 0xFF) / 255f;
        float db = (argb & 0xFF) / 255f;
        float ca = ((argb >>> 24) & 0xFF) / 255f;
        if (this.config.useNightColour) {
            final float night = nightFactor(this.dayTimeTicks(level));
            if (night > 0f) {
                final int nargb = this.config.nightColour.getEffectiveColourRGB();
                dr = lerp(dr, ((nargb >> 16) & 0xFF) / 255f, night);
                dg = lerp(dg, ((nargb >> 8) & 0xFF) / 255f, night);
                db = lerp(db, (nargb & 0xFF) / 255f, night);
                ca = lerp(ca, ((nargb >>> 24) & 0xFF) / 255f, night);
            }
        }
        this.appliedAlpha = ca;
        final float tint = this.config.worldTint / 100f;
        final float cr = lerp(dr, vr, tint);
        final float cg = lerp(dg, vg, tint);
        final float cb = lerp(db, vb, tint);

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
        this.ownFrame = data != null && data == this.lastOverridden;
        if (this.ownFrame && this.config.cullHidden && this.wanted() && this.blend >= 1f && this.appliedAlpha == 1f) {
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

    /**
     * Once per client tick: spawns the Moist Air mist and drip particles around the camera entity. Only while the
     * custom fog is shown (at least half faded in and the last frame's fog was ours), a level and a camera entity exist
     * and the game isn't paused. Client-side and purely visual. Like every {@link AfterTickFeature} it is only called
     * on SkyBlock.
     */
    @Override
    public void afterTick() {
        if (!this.config.moistAir || !this.ownFrame || this.blend < 0.5f || !this.wanted()) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        final ClientLevel level = minecraft.level;
        final Entity entity = minecraft.getCameraEntity();
        if (level == null || entity == null || minecraft.isPaused()) {
            return;
        }
        final double cx = entity.getX();
        final double cy = entity.getY();
        final double cz = entity.getZ();
        final RandomSource rnd = this.random;
        final BlockPos.MutableBlockPos pos = this.particlePos;
        int budget = MAX_PARTICLES_PER_TICK;

        // Mist: fine suspended droplets in the air around the camera.
        int mist = this.rollCount(this.config.moistMist * 0.06f);
        while (mist-- > 0 && budget > 0) {
            final double x = cx + (rnd.nextDouble() * 2.0 - 1.0) * 12.0;
            final double y = cy - 3.0 + rnd.nextDouble() * 9.0;
            final double z = cz + (rnd.nextDouble() * 2.0 - 1.0) * 12.0;
            pos.set(x, y, z);
            if (level.getBlockState(pos).isAir()) {
                level.addParticle(ParticleTypes.WHITE_ASH, x, y, z,
                        (rnd.nextDouble() - 0.5) * 0.02, 0.0, (rnd.nextDouble() - 0.5) * 0.02);
                budget--;
            }
        }

        // Drips: from the underside of solid blocks that have air below them.
        int drips = this.rollCount(this.config.moistDrips * 0.05f);
        final int bx = Mth.floor(cx);
        final int by = Mth.floor(cy);
        final int bz = Mth.floor(cz);
        while (drips-- > 0 && budget > 0) {
            final int x = bx + rnd.nextInt(21) - 10;
            final int y = by + rnd.nextInt(11) - 2;
            final int z = bz + rnd.nextInt(21) - 10;
            pos.set(x, y, z);
            final BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.blocksMotion() || !state.getFluidState().isEmpty()) {
                continue;
            }
            pos.set(x, y - 1, z);
            if (level.getBlockState(pos).isAir()) {
                level.addParticle(ParticleTypes.DRIPPING_WATER, x + rnd.nextDouble(), y - 0.05, z + rnd.nextDouble(), 0.0, 0.0, 0.0);
                budget--;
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

    /**
     * Eases {@link #cave} towards the darkness at the camera block (sky light 15 gives 0, sky light 0 gives 1) over
     * {@link #CAVE_EASE_SECONDS} of real time and returns it.
     */
    private float advanceCave(ClientLevel level, Camera camera) {
        final long now = System.nanoTime();
        final float elapsed = (now - this.lastCaveNanos) / 1.0e9f;
        this.lastCaveNanos = now;
        final float target = (15 - level.getBrightness(LightLayer.SKY, camera.blockPosition())) / 15f;
        if (elapsed > STALE_SECONDS) {
            this.cave = target;
        } else {
            final float step = Math.min(elapsed, MAX_DELTA_SECONDS) / CAVE_EASE_SECONDS;
            this.cave = target > this.cave ? Math.min(target, this.cave + step) : Math.max(target, this.cave - step);
        }
        return this.cave;
    }

    /**
     * The level's time of day in ticks, 0 to 23999 (0 sunrise, 6000 noon, 12000 sunset, 18000 midnight). The clock is
     * read at most twice a second (reading it allocates) and extrapolated at 20 ticks per second in between.
     */
    private long dayTimeTicks(ClientLevel level) {
        final long now = System.nanoTime();
        if (!this.clockSampled || now - this.clockSampleNanos > CLOCK_RESAMPLE_NANOS) {
            this.clockSample = level.getDefaultClockTime();
            this.clockSampleNanos = now;
            this.clockSampled = true;
        }
        return Math.floorMod(this.clockSample + (now - this.clockSampleNanos) / 50_000_000L, DAY_TICKS);
    }

    /** 0 by day, 1 at night; dusk (12000 to 13000) and dawn (23000 to 24000) take 1000 ticks each. */
    private static float nightFactor(long ticks) {
        if (ticks < 12000L) {
            return 0f;
        }
        if (ticks < 13000L) {
            return smoothstep((ticks - 12000L) / 1000f);
        }
        if (ticks < 23000L) {
            return 1f;
        }
        return 1f - smoothstep((ticks - 23000L) / 1000f);
    }

    /** The whole part of {@code average}, plus one with the probability of its fractional part. */
    private int rollCount(float average) {
        final int whole = (int) average;
        return whole + (this.random.nextFloat() < average - whole ? 1 : 0);
    }

    private static float smoothstep(float x) {
        return x * x * (3f - 2f * x);
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

}
