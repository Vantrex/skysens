package de.vantrex.skysens.client.bi;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.loader.api.FabricLoader;

/**
 * {@code /bidev} for testing BI in the offline dev client, where there is no Hypixel Mod API and so no SkyBlock join:
 * {@code join} / {@code quit} fire the SkyBlock join/quit events, {@code record [n]} records test events
 * ({@code dev.test}), {@code status} prints the upload status. Registered only in the development environment.
 */
final class BiDevCommand {

    private static final String TEST_TYPE = "dev.test";

    private BiDevCommand() {
    }

    static void registerInDevEnvironment(BiRecorder recorder) {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("bidev")
                        .then(ClientCommands.literal("join").executes(context -> {
                            EventListenerRegistry.REGISTRY.fireEvent(new SkyblockJoinEvent());
                            ClientUtil.sendPrefixed("§7BI dev: SkyBlock join fired.");
                            return 1;
                        }))
                        .then(ClientCommands.literal("quit").executes(context -> {
                            EventListenerRegistry.REGISTRY.fireEvent(new SkyblockQuitEvent());
                            ClientUtil.sendPrefixed("§7BI dev: SkyBlock quit fired.");
                            return 1;
                        }))
                        .then(ClientCommands.literal("record")
                                .executes(context -> record(recorder, 1))
                                .then(ClientCommands.argument("count", IntegerArgumentType.integer(1, 100_000))
                                        .executes(context -> record(recorder,
                                                IntegerArgumentType.getInteger(context, "count")))))
                        .then(ClientCommands.literal("status").executes(context -> {
                            ClientUtil.sendPrefixed("§7" + recorder.status().describe());
                            ClientUtil.sendPrefixed("§7Session cache " + TEST_TYPE + ": "
                                    + recorder.cache().total(TEST_TYPE) + ", time.active: "
                                    + recorder.cache().total(EventTypes.TIME_ACTIVE));
                            return 1;
                        }))));
    }

    private static int record(BiRecorder recorder, int count) {
        for (int i = 0; i < count; i++) {
            recorder.record(BiEvent.delta(TEST_TYPE).key("TEST").amount(1).coins(1)
                    .attribute("index", Integer.toString(i)));
        }
        ClientUtil.sendPrefixed("§7BI dev: recorded " + count + " test event(s).");
        return 1;
    }
}
