package de.vantrex.skysens.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import de.vantrex.skysens.client.backend.PremiumStatus;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.bi.BiCommands;
import de.vantrex.skysens.client.features.diana.DianaCommands;
import de.vantrex.skysens.client.features.macro.action.TransferWaitQueue;
import de.vantrex.skysens.client.features.networth.NetworthCommands;
import de.vantrex.skysens.client.features.visuals.SharedPlayerScaleService;
import de.vantrex.skysens.client.features.visuals.VisualsSettingsTransfer;
import de.vantrex.skysens.client.features.visuals.fireveil.FireVeilCommands;
import de.vantrex.skysens.client.features.visuals.fireveil.FireVeilSimulator;
import de.vantrex.skysens.client.skyblock.server.TransferCooldownTracker;
import de.vantrex.skysens.client.update.DevUpdateService;
import de.vantrex.skysens.client.ui.HudEditorScreen;
import de.vantrex.skysens.client.ui.SkysensConfigScreen;
import de.vantrex.skysens.client.core.command.CommandAliases;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.platform.hook.ChatHandler;
import de.vantrex.skysens.client.platform.hook.HudHandlers;
import de.vantrex.skysens.client.platform.hook.TooltipHandlers;
import de.vantrex.skysens.client.platform.hook.PreviewRendererHooks;
import de.vantrex.skysens.client.platform.hook.KeyHandlers;
import de.vantrex.skysens.client.platform.hook.TickHandlers;
import de.vantrex.skysens.client.platform.hook.UseHandlers;
import de.vantrex.skysens.client.platform.hook.WorldRenderHandlers;
import de.vantrex.skysens.client.features.dungeon.RewardChestFeature;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.core.feature.FeatureService;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.features.sensitivity.SensitivityService;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.fabricmc.api.ClientModInitializer;
import de.vantrex.skysens.client.features.macro.MacroCommands;
import de.vantrex.skysens.client.features.macro.MacroService;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.hypixel.data.type.GameType;
import de.vantrex.skysens.client.skyblock.party.PartyTracker;
import net.hypixel.modapi.HypixelModAPI;
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

import java.io.File;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

@Getter
public class SkysensClient implements ClientModInitializer {

    @Getter
    private static SkysensClient instance;
    // Daemon threads so the scheduler never keeps the JVM alive after Minecraft stops
    // (otherwise the client shutdown watchdog writes a crash report).
    public static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "SkySens Scheduler");
        thread.setDaemon(true);
        return thread;
    });

    private boolean isOnSkyBlock = false;
    /** Name of the Hypixel server we are on, e.g. "mini123AB", from the Mod API location packet. */
    private String serverName;
    private LocationService locationService;

    public SkysensClient() {
        instance = this;
    }

    @Override
    public void onInitializeClient() {
        this.createConfigDirectory();
        RepositoryRegistry.loadRepositories();
        SkysensConfig.getConfig(); // creating the config loads it from disk
        MacroService.getInstance().init();
        TransferWaitQueue.init();
        this.locationService = LocationService.getInstance();
        this.initHypixelApiHandler();
        Runtime.getRuntime().addShutdownHook(new Thread(SkysensConfig.getConfig()::saveToFile));
        Runtime.getRuntime().addShutdownHook(new Thread(RepositoryRegistry::saveRepositories));
        registerCommands();
        SensitivityService.getInstance().initConfigHooks();
        UseHandlers.register();
        TickHandlers.register();
        ChatHandler.register();
        KeyHandlers.register();
        HudHandlers.register();
        TooltipHandlers.register();
        WorldRenderHandlers.register();
        FireVeilSimulator.getInstance().init();
        PreviewRendererHooks.register(); // config screen previews (T067)
        ProfitService.getInstance(); // starts counting time on SkyBlock
        SkysensBackend.getInstance().start(); // backend login at game start, renewals
        PremiumStatus.getInstance().init(); // premium flag, refreshed on every backend login
        SharedPlayerScaleService.getInstance().init(); // shared player scales
        BiRecorder.getInstance().init(); // BI: session cache always, queue/upload only when enabled
        BiCommands.init(); // lets the BI options open the dashboard
        DevUpdateService.getInstance().init();
    }

    private void createConfigDirectory() {
        File globalConfigDir = FabricLoader.getInstance().getConfigDir().toFile();
        if (!globalConfigDir.exists())
            globalConfigDir.mkdirs();
        final File skysensConfigDir = new File(globalConfigDir, "skysens");
        if (!skysensConfigDir.exists())
            skysensConfigDir.mkdirs();
    }

    private void initHypixelApiHandler() {
        final var api = HypixelModAPI.getInstance();
        api.subscribeToEventPacket(ClientboundLocationPacket.class);
        api.createHandler(ClientboundLocationPacket.class, packet -> {
            this.serverName = packet.getServerName();
            final String switchedTo = this.serverName;
            Minecraft.getInstance().execute(() -> TransferCooldownTracker.getInstance().onServerSwitch(switchedTo));
            var serverType = (GameType) packet.getServerType()
                    .filter(serverType1 -> serverType1 instanceof GameType)
                    .orElse(null);
            final boolean currentlyOnSkyBlock = this.isOnSkyBlock;
            if (!GameType.SKYBLOCK.equals(serverType)) {
                this.isOnSkyBlock = false;
                if (currentlyOnSkyBlock) {
                    EventListenerRegistry.REGISTRY.fireEvent(new SkyblockQuitEvent());
                }
                return;
            }
            this.isOnSkyBlock = true;
            if (!currentlyOnSkyBlock) {
                EventListenerRegistry.REGISTRY.fireEvent(new SkyblockJoinEvent());
            }
            var lobbyName = packet.getLobbyName().orElse(null);
            var mode = packet.getMode().orElse(null);
            var map = packet.getMap().orElse(null);
            ClientUtil.sendDebug("Server: " + this.serverName + " | Lobby: " + lobbyName + " | Map: " + map + " | Mode: " + mode);
            this.locationService.handleLocationUpdate(map, mode);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
            PartyTracker.getInstance().reset();
            CommandAliases.reset();
            if (this.isOnSkyBlock) {
                this.isOnSkyBlock = false;
                EventListenerRegistry.REGISTRY.fireEvent(new SkyblockQuitEvent());
            }
        });
    }

    private int showChestProfit() {
        ClientUtil.sendPrefixed(RewardChestFeature.summary("session", FeatureService.getInstance().getRewardChestFeature().getSession()));
        ClientUtil.sendPrefixed(RewardChestFeature.summary("all time", RepositoryRegistry.PROFIT_REPOSITORY.dungeonChests));
        RepositoryRegistry.PROFIT_REPOSITORY.dungeonChests.byKey.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> ClientUtil.sendPrefixed(RewardChestFeature.summary(entry.getKey(), entry.getValue())));
        return 1;
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            final var skysensNode = dispatcher.register(ClientCommands.literal("skysens")
                    .executes(context -> {
                        Minecraft client = Minecraft.getInstance();
                        // Schedule the screen opening on the main thread
                        client.execute(() -> {
                            // Don't return to the chat screen the command was typed in
                            Screen parent = client.gui.screen() instanceof ChatScreen ? null : client.gui.screen();
                            client.gui.setScreen(new SkysensConfigScreen(parent));
                        });
                        return 1;
                    })
                    .then(ClientCommands.literal("dev")
                            .executes(context -> {
                                Minecraft client = Minecraft.getInstance();
                                client.execute(() -> {
                                    Screen parent = client.gui.screen() instanceof ChatScreen ? null : client.gui.screen();
                                    client.gui.setScreen(new SkysensConfigScreen(parent, true));
                                });
                                return 1;
                            }))
                    .then(MacroCommands.node())
                    .then(BiCommands.node())
                    .then(DianaCommands.node())
                    .then(NetworthCommands.node())
                    .then(FireVeilCommands.node())
                    .then(ClientCommands.literal("hud")
                            .executes(context -> {
                                HudEditorScreen.open();
                                return 1;
                            }))
                    .then(ClientCommands.literal("scale")
                            .then(ClientCommands.literal("export")
                                    .executes(context -> VisualsSettingsTransfer.export()))
                            .then(ClientCommands.literal("import")
                                    .executes(context -> VisualsSettingsTransfer.importFrom(Minecraft.getInstance().keyboardHandler.getClipboard()))
                                    .then(ClientCommands.argument("data", StringArgumentType.greedyString())
                                            .executes(context -> VisualsSettingsTransfer.importFrom(StringArgumentType.getString(context, "data")))))
                            .then(ClientCommands.literal("reset")
                                    .executes(context -> VisualsSettingsTransfer.reset())))
                    .then(ClientCommands.literal("dungeon")
                            .then(ClientCommands.literal("profit")
                                    .executes(context -> this.showChestProfit())
                                    .then(ClientCommands.literal("reset")
                                            .executes(context -> {
                                                FeatureService.getInstance().getRewardChestFeature().getSession().reset();
                                                ProfitService.getInstance().resetSessionChests();
                                                ClientUtil.sendPrefixed("§7Session chest profit reset.");
                                                return 1;
                                            })
                                            .then(ClientCommands.literal("alltime")
                                                    .executes(context -> {
                                                        RepositoryRegistry.PROFIT_REPOSITORY.dungeonChests.reset();
                                                        ProfitService.getInstance().resetAllTimeChests();
                                                        ClientUtil.sendPrefixed("§7All-time chest profit reset.");
                                                        return 1;
                                                    }))))));
            // Short aliases, only while the server has no command of that name (see CommandAliases)
            dispatcher.register(ClientCommands.literal(CommandAliases.SENS)
                    .requires(source -> CommandAliases.isAvailable(CommandAliases.SENS))
                    .executes(skysensNode.getCommand())
                    .redirect(skysensNode));
            dispatcher.register(BiCommands.node()
                    .requires(source -> CommandAliases.isAvailable(CommandAliases.BI)));
            dispatcher.register(ClientCommands.literal("mocklocation")
                    .then(ClientCommands.argument("location", StringArgumentType.string())
                            .executes(context -> {
                                String location = StringArgumentType.getString(context, "location");
                                if (location.equals("null")) {
                                    location = null;
                                }
                                // matches either a mode (mining_3) or a map name ("Dwarven Mines")
                                this.locationService.handleLocationUpdate(location, location);
                                return 1;
                            })));
        });
    }

}
