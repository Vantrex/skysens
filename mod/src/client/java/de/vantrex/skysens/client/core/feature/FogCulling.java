package de.vantrex.skysens.client.core.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Shared checks for the mixins that skip drawing what a {@link FogFeature} fully hides ({@link FogFeature#cullDistance()}).
 * Called per entity, block entity and terrain section, so everything here is primitive math without allocations.
 */
public final class FogCulling {

    /** Extra blocks around the cull distance for block entities, whose rendering can reach past their block. */
    private static final double BLOCK_ENTITY_MARGIN = 2.0;
    /** Extra blocks around the cull distance for entities, on top of their bounding box size. */
    private static final double ENTITY_MARGIN = 2.0;

    private FogCulling() {
    }

    /** The largest non-negative {@link FogFeature#cullDistance()} of all fog features, or {@code -1f} for none. */
    public static float cullDistance() {
        final List<FogFeature> features = FeatureService.getInstance().getFeatureRegistry().getFogFeature();
        float max = -1f;
        for (int i = 0; i < features.size(); i++) {
            final float distance = features.get(i).cullDistance();
            if (distance > max) {
                max = distance;
            }
        }
        return max;
    }

    /** Whether {@code entity} is fully hidden by the fog. {@code x, y, z} is the camera position. */
    public static boolean shouldCullEntity(Entity entity, double x, double y, double z) {
        final float cull = cullDistance();
        if (cull < 0f) {
            return false;
        }
        final Entity camera = Minecraft.getInstance().getCameraEntity();
        if (entity == camera || (camera != null && entity == camera.getVehicle())) {
            return false;
        }
        // The glow outline is not fogged.
        if (entity.isCurrentlyGlowing()) {
            return false;
        }
        final double limit = cull + entity.getBoundingBox().getSize() + ENTITY_MARGIN;
        final double dx = entity.getX() - x;
        final double dy = entity.getY() - y;
        final double dz = entity.getZ() - z;
        return dx * dx + dy * dy + dz * dz > limit * limit;
    }

    /** Whether a block entity in block {@code (bx, by, bz)} is fully hidden by the fog, seen from {@code camera}. */
    public static boolean shouldCullBlockEntity(int bx, int by, int bz, Vec3 camera) {
        final float cull = cullDistance();
        if (cull < 0f) {
            return false;
        }
        final double limit = cull + BLOCK_ENTITY_MARGIN;
        final double dx = bx + 0.5 - camera.x;
        final double dy = by + 0.5 - camera.y;
        final double dz = bz + 0.5 - camera.z;
        return dx * dx + dy * dy + dz * dz > limit * limit;
    }

    /** The chunk radius around the camera section that covers a cull distance; everything inside can still be seen. */
    public static int chunkRadius(float cullDistance) {
        return (int) Math.ceil(cullDistance / 16f) + 1;
    }

    /** The view distance (in chunks) the terrain graph should use, given vanilla's. */
    public static int terrainViewDistance(int vanilla) {
        final float cull = cullDistance();
        return cull < 0f ? vanilla : Math.min(vanilla, chunkRadius(cull));
    }

}
