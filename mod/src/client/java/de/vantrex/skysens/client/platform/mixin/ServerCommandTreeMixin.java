package de.vantrex.skysens.client.platform.mixin;

import com.mojang.brigadier.CommandDispatcher;
import de.vantrex.skysens.client.core.command.CommandAliases;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the server's command tree for {@link CommandAliases}. The low priority makes this run before Fabric's own
 * RETURN injection into {@code handleCommands}, which merges the client commands into the same tree.
 */
@Mixin(value = ClientPacketListener.class, priority = 500)
public abstract class ServerCommandTreeMixin {

    @Shadow
    private CommandDispatcher<SharedSuggestionProvider> commands;

    @Inject(method = "handleCommands", at = @At("RETURN"))
    private void skysens$readServerTree(ClientboundCommandsPacket packet, CallbackInfo ci) {
        CommandAliases.onServerTree(this.commands.getRoot());
    }
}
