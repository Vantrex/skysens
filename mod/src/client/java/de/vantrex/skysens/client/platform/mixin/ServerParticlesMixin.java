package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.core.feature.ServerParticleFeature;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** {@link ServerParticleFeature}: particle packets of the server, before their particles spawn. */
@Mixin(ClientPacketListener.class)
public abstract class ServerParticlesMixin {

    // after ensureRunningOnSameThread, so this only runs once, on the client thread
    @Inject(
            method = "handleParticleEvent",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void skysens$serverParticles$Head(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        for (final ServerParticleFeature feature : FeatureService.getInstance().getFeatureRegistry().getServerParticleFeature()) {
            if (feature.isActive()) {
                feature.serverParticles$Head(packet, ci);
                if (ci.isCancelled()) {
                    return;
                }
            }
        }
    }

}
