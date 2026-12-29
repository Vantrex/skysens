package de.vantrex.skysens.client.features.visuals.fireveil;

import com.mojang.authlib.GameProfile;
import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.FireVeilAccordion;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * {@code /skysens fireveil test}: plays a veil around the player and one around a client-side dummy with a wand that
 * walks in a small circle next to them. The flames are real particle packets given to the packet listener, so they take
 * the same way as the server's. Only for singleplayer worlds that aren't open to LAN, see {@link #isAvailable()}; there
 * it also works outside the configured scope. The dummy can't be clicked, pushes nobody and doesn't block placing blocks.
 */
public final class FireVeilSimulator {

    @Getter
    private static final FireVeilSimulator instance = new FireVeilSimulator();

    private static final int VEIL_TICKS = 5 * 20;
    /** Keeps the dummy and the feature running until the veils have faded out. */
    private static final int TAIL_TICKS = 30;
    private static final int FLAMES_PER_TICK = 6;
    private static final int DUMMY_ENTITY_ID = -110_110;
    private static final double DUMMY_DISTANCE = 5;
    private static final double DUMMY_WALK_RADIUS = 1.2;

    private final RandomSource random = RandomSource.create();
    private boolean running;
    private boolean fromCentre;
    private int tick;
    private ClientLevel level;
    private RemotePlayer dummy;
    private Vec3 dummyCentre;

    private FireVeilSimulator() {
    }

    public void init() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    boolean isRunning() {
        return this.running;
    }

    /** Whether the own client runs the world and nobody else can join it: not on servers, Realms or LAN. */
    static boolean isAvailable() {
        final Minecraft minecraft = Minecraft.getInstance();
        final IntegratedServer server = minecraft.getSingleplayerServer();
        return minecraft.hasSingleplayerServer() && server != null && !server.isPublished();
    }

    /** {@code fromCentre}: the flames start at the caster and fly outwards, instead of starting on the ring. */
    int start(boolean fromCentre) {
        final Minecraft minecraft = Minecraft.getInstance();
        final LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !isAvailable()) {
            return 0;
        }
        this.stop();
        final FireVeilAccordion config = SkysensConfig.getInstance().visualsCategory.fireVeil;
        this.running = true;
        this.fromCentre = fromCentre;
        this.tick = 0;
        this.level = minecraft.level;
        final double yaw = Math.toRadians(player.getYRot());
        this.dummyCentre = player.position().add(-Math.sin(yaw) * DUMMY_DISTANCE, 0, Math.cos(yaw) * DUMMY_DISTANCE);
        this.dummy = new Dummy(this.level, new GameProfile(UUID.randomUUID(), "FireVeilTest"));
        this.dummy.setId(DUMMY_ENTITY_ID);
        this.dummy.setItemInHand(InteractionHand.MAIN_HAND, wand());
        this.moveDummy();
        this.dummy.setOldPosAndRot();
        this.level.addEntity(this.dummy);
        FireVeilFeature.getInstance().onItemRightClick(wand());
        ClientUtil.sendPrefixed("§7Fire Veil test: your own veil and one of another player. Flames hidden: own §f"
                + (config.hideOwn ? "yes" : "no") + "§7, others §f" + (config.hideOthers ? "yes" : "no")
                + "§7, replacement §f" + config.style);
        return 1;
    }

    private void stop() {
        if (!this.running) {
            return;
        }
        this.running = false;
        if (this.level != null && this.level == Minecraft.getInstance().level) {
            this.level.removeEntity(DUMMY_ENTITY_ID, Entity.RemovalReason.DISCARDED);
        }
        this.dummy = null;
        this.level = null;
    }

    private void tick(Minecraft minecraft) {
        if (!this.running) {
            return;
        }
        // checked while paused too: a world is opened to LAN from the pause menu
        if (!isAvailable()) {
            this.stop();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        if (minecraft.level != this.level || minecraft.player == null || this.tick > VEIL_TICKS + TAIL_TICKS) {
            this.stop();
            return;
        }
        this.tick++;
        this.moveDummy();
        if (!SkysensClient.getInstance().isOnSkyBlock()) {
            // the tick hook only runs on SkyBlock
            FireVeilFeature.getInstance().afterTick();
        }
        if (this.tick <= VEIL_TICKS) {
            this.sendFlames(minecraft.player, minecraft.player);
            this.sendFlames(minecraft.player, this.dummy);
        }
    }

    private void moveDummy() {
        final double angle = this.tick * 0.12;
        this.dummy.setPos(this.dummyCentre.add(Math.cos(angle) * DUMMY_WALK_RADIUS, 0, Math.sin(angle) * DUMMY_WALK_RADIUS));
        this.dummy.setYRot((float) Math.toDegrees(angle));
        this.dummy.setYHeadRot((float) Math.toDegrees(angle));
        this.dummy.setOnGround(true);
    }

    private void sendFlames(LocalPlayer self, Player caster) {
        for (int i = 0; i < FLAMES_PER_TICK; i++) {
            final double angle = this.random.nextDouble() * 2 * Math.PI;
            final double cos = Math.cos(angle);
            final double sin = Math.sin(angle);
            final double radius = this.fromCentre ? 0 : VeilRules.RADIUS;
            // count 0: the offsets are the direction the single flame flies in
            final ClientboundLevelParticlesPacket packet = new ClientboundLevelParticlesPacket(ParticleTypes.FLAME, true, false,
                    caster.getX() + radius * cos, caster.getY() + 0.2, caster.getZ() + radius * sin,
                    this.fromCentre ? (float) (0.4 * cos) : 0f, this.fromCentre ? 0f : 0.12f, this.fromCentre ? (float) (0.4 * sin) : 0f,
                    VeilRules.FLAME_SPEED, 0);
            self.connection.handleParticleEvent(packet);
        }
    }

    private static ItemStack wand() {
        final ItemStack stack = new ItemStack(Items.BLAZE_ROD);
        final CompoundTag tag = new CompoundTag();
        tag.putString("id", HeldItems.WAND_ID);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    /** A player only to the eye: the server doesn't know its id, so nothing may act on it. */
    private static final class Dummy extends RemotePlayer {

        private Dummy(ClientLevel level, GameProfile profile) {
            super(level, profile);
            // checked before the client places a block
            this.blocksBuilding = false;
        }

        @Override
        public boolean isPickable() {
            return false;
        }

        @Override
        public boolean isPushable() {
            return false;
        }

        /** On the client, this is how another player pushes the own one, whether or not it is pushable itself. */
        @Override
        protected void pushEntities() {
        }
    }

}
