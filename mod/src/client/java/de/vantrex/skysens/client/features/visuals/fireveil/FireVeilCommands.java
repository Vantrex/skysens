package de.vantrex.skysens.client.features.visuals.fireveil;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** The /skysens fireveil subtree: {@code test [centre]} and {@code capture}. */
public final class FireVeilCommands {

    private FireVeilCommands() {
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommands.literal("fireveil")
                .then(ClientCommands.literal("test")
                        .executes(context -> FireVeilSimulator.getInstance().start(false))
                        .then(ClientCommands.literal("centre")
                                .executes(context -> FireVeilSimulator.getInstance().start(true))))
                .then(ClientCommands.literal("capture")
                        .executes(context -> FireVeilCapture.getInstance().toggle()));
    }

}
