package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.skyblock.lag.ServerTickCounter;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds {@link ServerTickCounter} with ping packets, counted only for its debug line (not one per tick on Hypixel). */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ServerTickMixin {

    // after ensureRunningOnSameThread, so this only runs once, on the client thread (in order with chat messages)
    @Inject(
            method = "handlePing",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void skysens$onPing(ClientboundPingPacket packet, CallbackInfo ci) {
        ServerTickCounter.getInstance().onPing(packet.getId());
    }

}
