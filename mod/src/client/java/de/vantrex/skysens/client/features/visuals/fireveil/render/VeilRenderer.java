package de.vantrex.skysens.client.features.visuals.fireveil.render;

import de.vantrex.skysens.client.features.visuals.config.FireVeilStyle;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Draws the {@link VeilShapes} around casters: follows their interpolated position, keeps the shape on the ground when
 * they jump, and grows and fades in and out in real time.
 */
public final class VeilRenderer {

    private static final RenderType RENDER_TYPE = VeilRenderType.INSTANCE;
    private static final float FADE_IN_SECONDS = 0.35f;
    private static final float FADE_OUT_SECONDS = 0.5f;
    /** Longest frame time that advances an animation, so a lag spike doesn't skip it. */
    private static final float MAX_DELTA_SECONDS = 0.1f;
    /** The shape stays on the ground below a caster in the air up to this height, above that it follows them. */
    private static final double MAX_LIFT = 3.0;
    private static final float GROUND_EASE_PER_SECOND = 14f;
    private static final double MAX_DISTANCE_SQR = 96 * 96;
    /** Weaker around the camera itself, so it doesn't distract. */
    private static final float FIRST_PERSON_STRENGTH = 0.8f;

    private final Map<UUID, Visual> visuals = new HashMap<>();
    private final long startNanos = System.nanoTime();
    private long lastNanos = System.nanoTime();

    public void clear() {
        this.visuals.clear();
    }

    public boolean isIdle() {
        return this.visuals.isEmpty();
    }

    /** Draws one frame. {@code casters} are the players with a veil right now; the others fade out. */
    public void render(LevelRenderContext context, Set<UUID> casters, FireVeilStyle style, int argb, float radius) {
        final long now = System.nanoTime();
        final float delta = Math.min((now - this.lastNanos) / 1.0e9f, MAX_DELTA_SECONDS);
        this.lastNanos = now;
        for (final UUID caster : casters) {
            this.visuals.computeIfAbsent(caster, id -> new Visual());
        }
        if (this.visuals.isEmpty()) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        final ClientLevel level = minecraft.level;
        if (level == null) {
            this.clear();
            return;
        }
        final float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        final CameraRenderState camera = context.levelState().cameraRenderState;
        final float strength = (argb >>> 24) / 255f;
        final List<Placed> placed = new ArrayList<>(this.visuals.size());
        final Iterator<Map.Entry<UUID, Visual>> iterator = this.visuals.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, Visual> entry = iterator.next();
            final Visual visual = entry.getValue();
            final Player player = level.getPlayerByUUID(entry.getKey());
            visual.advance(casters.contains(entry.getKey()) && player != null, delta);
            if (visual.fade <= 0f) {
                iterator.remove();
                continue;
            }
            if (player != null) {
                visual.follow(player.getPosition(partialTick), player.onGround(), delta);
            }
            final Vec3 position = visual.position;
            if (position == null || position.distanceToSqr(camera.pos) > MAX_DISTANCE_SQR
                    || !camera.cullFrustum.isVisible(AABB.ofSize(position, 2 * radius + 2, 5, 2 * radius + 2))) {
                continue;
            }
            final boolean firstPerson = player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
            placed.add(new Placed(
                    (float) (position.x - camera.pos.x),
                    (float) (position.y - camera.pos.y),
                    (float) (position.z - camera.pos.z),
                    strength * (float) Mth.smoothstep(visual.fade) * (firstPerson ? FIRST_PERSON_STRENGTH : 1f),
                    radius * visual.scale()));
        }
        if (placed.isEmpty()) {
            return;
        }
        final double time = (now - this.startNanos) / 1.0e9;
        final VeilShapes shapes = new VeilShapes(argb);
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RENDER_TYPE, (pose, buffer) -> {
            for (int i = 0; i < placed.size(); i++) {
                final Placed veil = placed.get(i);
                final VeilMesh mesh = new VeilMesh(buffer, pose, veil.x, veil.y, veil.z, veil.strength);
                shapes.draw(style, mesh, time + i * 1.37, veil.radius);
            }
        });
    }

    /** A veil in this frame, relative to the camera. */
    private record Placed(float x, float y, float z, float strength, float radius) {
    }

    private static final class Visual {

        private float fade;
        private boolean ending;
        private Vec3 position;
        /** The height the shape lies at, eased towards the caster's ground. */
        private double height;
        private double ground;

        private void advance(boolean active, float delta) {
            this.ending = !active;
            this.fade = Math.clamp(this.fade + (active ? delta / FADE_IN_SECONDS : -delta / FADE_OUT_SECONDS), 0f, 1f);
        }

        /** Grows out of the caster at the start and spreads a little at the end. */
        private float scale() {
            final float rest = 1f - this.fade;
            return this.ending ? 1f + 0.12f * rest * rest : 1f - 0.65f * rest * rest * rest;
        }

        private void follow(Vec3 feet, boolean onGround, float delta) {
            if (this.position == null) {
                this.ground = feet.y;
                this.height = feet.y;
            }
            if (onGround || feet.y < this.ground) {
                this.ground = feet.y;
            } else if (feet.y > this.ground + MAX_LIFT) {
                this.ground = feet.y - MAX_LIFT;
            }
            if (Math.abs(this.ground - this.height) > 2 * MAX_LIFT) {
                this.height = this.ground;
            } else {
                this.height += (this.ground - this.height) * (1 - Math.exp(-GROUND_EASE_PER_SECOND * delta));
            }
            this.position = new Vec3(feet.x, this.height, feet.z);
        }

    }

}
