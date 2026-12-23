package de.vantrex.skysens.client.platform.mixin;

import de.vantrex.skysens.client.platform.hook.ChatHandler;
import de.vantrex.skysens.client.skyblock.lag.ServerTickCounter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands every system chat packet to the {@code RawGameMessageListeningFeature}s before {@code ChatListener} runs
 * Fabric's message events, so before other mods can cancel or rewrite the message. Also tells {@link ServerTickCounter}
 * when each packet arrived on the network thread and which one the client thread is handling (run lag report).
 */
@Mixin(ClientPacketListener.class)
public abstract class SystemChatPacketMixin {

    // HEAD runs twice: first on the network thread (arrival), then on the client thread after
    // ensureRunningOnSameThread re-queued the packet; only the first call counts
    @Inject(method = "handleSystemChat", at = @At("HEAD"))
    private void skysens$onSystemChatArrived(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (!packet.overlay() && !Minecraft.getInstance().isSameThread()) {
            ServerTickCounter.getInstance().onChatArrived(packet, System.nanoTime());
        }
    }

    // after ensureRunningOnSameThread, so this only runs once, on the client thread
    @Inject(
            method = "handleSystemChat",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void skysens$onSystemChat(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (!packet.overlay()) {
            ServerTickCounter.getInstance().onChatHandling(packet);
        }
        ChatHandler.onRawGameMessage(packet.content(), packet.overlay());
    }

    // only reached on the client thread (the network thread's call ends in ensureRunningOnSameThread)
    @Inject(method = "handleSystemChat", at = @At("RETURN"))
    private void skysens$onSystemChatHandled(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (!packet.overlay()) {
            ServerTickCounter.getInstance().onChatHandled();
        }
    }
}
