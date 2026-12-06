package de.vantrex.skysens.client.features.networth;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** The /skysens networth subtree: {@code dump start|stop|zip}, see {@link NetworthDumpFeature}. */
public final class NetworthCommands {

    private NetworthCommands() {
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        final NetworthDumpFeature dump = NetworthDumpFeature.getInstance();
        return ClientCommands.literal("networth")
                .then(ClientCommands.literal("dump")
                        .then(ClientCommands.literal("start").executes(context -> dump.start()))
                        .then(ClientCommands.literal("stop").executes(context -> dump.stop()))
                        .then(ClientCommands.literal("zip").executes(context -> dump.zip())));
    }

}
