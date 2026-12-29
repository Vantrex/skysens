package de.vantrex.skysens.client.features.visuals.fireveil;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.ItemRightClickFeature;
import de.vantrex.skysens.client.core.feature.ServerParticleFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.core.feature.WorldRenderFeature;
import de.vantrex.skysens.client.features.visuals.config.FireVeilAccordion;
import de.vantrex.skysens.client.features.visuals.config.FireVeilScope;
import de.vantrex.skysens.client.features.visuals.config.FireVeilStyle;
import de.vantrex.skysens.client.features.visuals.fireveil.render.VeilRenderer;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import lombok.Getter;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Fire Veil (Visuals → Fire Veil): hides the flames of the own and of other players' Fire Veil Wands and shows a
 * replacement around those casters. {@link VeilTracker} decides whose flame a particle packet is. Visual only.
 */
@SkySensFeature
public final class FireVeilFeature implements ServerParticleFeature, ItemRightClickFeature, AfterTickFeature, WorldRenderFeature {

    @Getter
    private static final FireVeilFeature instance = new FireVeilFeature();

    private static final float DUST_SIZE = 1.3f;

    private final FireVeilAccordion config = SkysensConfig.getInstance().visualsCategory.fireVeil;
    private final VeilTracker tracker = new VeilTracker();
    private final HeldItems heldItems = new HeldItems();
    private final VeilRenderer renderer = new VeilRenderer();
    private final FireVeilCapture capture = FireVeilCapture.getInstance();
    private final RandomSource random = RandomSource.create();
    /** The level everything tracked belongs to. */
    private ClientLevel level;

    private FireVeilFeature() {
    }

    @Override
    public boolean isActive() {
        return this.isHiding() || this.capture.isRunning() || !this.renderer.isIdle();
    }

    private boolean isHiding() {
        return (this.config.hideOwn || this.config.hideOthers) && this.isInScope();
    }

    private boolean isInScope() {
        return this.config.scope == FireVeilScope.EVERYWHERE
                || SkysensClient.getInstance().isOnSkyBlock()
                && LocationService.getInstance().getCurrentLocation() == SkyblockLocationEnum.KUUDRA
                || FireVeilSimulator.getInstance().isRunning();
    }

    private boolean hides(boolean own) {
        return own ? this.config.hideOwn : this.config.hideOthers;
    }

    @Override
    public void onItemRightClick(@NotNull ItemStack itemStack) {
        final LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !HeldItems.read(itemStack).wand()) {
            return;
        }
        this.checkLevel();
        this.tracker.ownUse(player.getUUID(), player.getX(), player.getY(), player.getZ(), Util.getMillis());
        this.capture.ownUse(player);
    }

    @Override
    public void afterTick() {
        this.checkLevel();
        final LocalPlayer self = Minecraft.getInstance().player;
        if (this.level == null || self == null) {
            return;
        }
        final long now = Util.getMillis();
        for (final Player player : this.level.players()) {
            this.tracker.observe(player.getUUID(), player == self, player.getX(), player.getY(), player.getZ(),
                    player != self && this.heldItems.of(player).wand(), now);
        }
        this.tracker.expire(now);
        this.capture.tick();
    }

    @Override
    public void serverParticles$Head(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        final ParticleOptions particle = packet.getParticle();
        if (particle.getType() != ParticleTypes.FLAME) {
            if (this.capture.isRunning()) {
                this.capture.otherParticle(packet);
            }
            return;
        }
        this.checkLevel();
        final Optional<VeilTracker.Caster> caster = this.tracker.match(
                packet.getX(), packet.getY(), packet.getZ(), packet.getMaxSpeed(), Util.getMillis());
        if (this.capture.isRunning()) {
            this.capture.flame(packet, caster.map(VeilTracker.Caster::id).orElse(null), this.heldItems);
        }
        if (caster.isEmpty() || !this.hides(caster.get().own()) || !this.isHiding()) {
            return;
        }
        ci.cancel();
        if (this.config.style == FireVeilStyle.SOUL_FLAMES) {
            this.spawn(packet, ParticleTypes.SOUL_FIRE_FLAME);
        } else if (this.config.style == FireVeilStyle.DUST) {
            this.spawn(packet, new DustParticleOptions(this.config.colour.getEffectiveColourRGB() & 0xFFFFFF, DUST_SIZE));
        }
    }

    /** Spawns other particles where the packet's would have been, with the same spread and speed. */
    private void spawn(ClientboundLevelParticlesPacket packet, ParticleOptions particle) {
        final float speed = packet.getMaxSpeed();
        if (packet.getCount() == 0) {
            this.level.addParticle(particle, packet.isOverrideLimiter(), packet.alwaysShow(),
                    packet.getX(), packet.getY(), packet.getZ(),
                    speed * packet.getXDist(), speed * packet.getYDist(), speed * packet.getZDist());
            return;
        }
        for (int i = 0; i < packet.getCount(); i++) {
            this.level.addParticle(particle, packet.isOverrideLimiter(), packet.alwaysShow(),
                    packet.getX() + this.random.nextGaussian() * packet.getXDist(),
                    packet.getY() + this.random.nextGaussian() * packet.getYDist(),
                    packet.getZ() + this.random.nextGaussian() * packet.getZDist(),
                    this.random.nextGaussian() * speed, this.random.nextGaussian() * speed, this.random.nextGaussian() * speed);
        }
    }

    @Override
    public void renderWorld(LevelRenderContext context) {
        final FireVeilStyle style = this.config.style;
        if (style == null || !style.isDrawn() || this.level != Minecraft.getInstance().level) {
            this.renderer.clear();
            return;
        }
        final Set<UUID> casters = new HashSet<>();
        if (this.isHiding()) {
            for (final VeilTracker.Caster caster : this.tracker.active(Util.getMillis())) {
                if (this.hides(caster.own())) {
                    casters.add(caster.id());
                }
            }
        }
        this.renderer.render(context, casters, style, this.config.colour.getEffectiveColourRGB(), (float) VeilRules.RADIUS);
    }

    /** Forgets everything after a server switch. */
    private void checkLevel() {
        final ClientLevel current = Minecraft.getInstance().level;
        if (current != this.level) {
            this.level = current;
            this.tracker.clear();
            this.heldItems.clear();
            this.renderer.clear();
        }
    }

}
