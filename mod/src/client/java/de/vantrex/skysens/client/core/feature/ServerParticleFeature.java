package de.vantrex.skysens.client.core.feature;

import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sees every particle packet of the server before its particles spawn, also off SkyBlock. Particles the client makes
 * itself (torches, footsteps, ...) don't come through here. Called on the client thread, up to hundreds of times per
 * tick: check the particle type first.
 */
public interface ServerParticleFeature extends Feature {

    /** Cancelling {@code ci} drops the particles; no later feature sees the packet then. */
    void serverParticles$Head(ClientboundLevelParticlesPacket packet, CallbackInfo ci);

}
