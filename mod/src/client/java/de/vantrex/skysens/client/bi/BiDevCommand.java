package de.vantrex.skysens.client.bi;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.features.dungeon.DungeonRunCompleteEvent;
import de.vantrex.skysens.client.skyblock.diana.MythologicalMob;
import de.vantrex.skysens.client.skyblock.event.*;
import de.vantrex.skysens.client.skyblock.event.BitsBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.EssenceGainEvent;
import de.vantrex.skysens.client.skyblock.event.KuudraRunCompleteEvent;
import de.vantrex.skysens.client.skyblock.event.MotesBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.PlayerDeathEvent;
import de.vantrex.skysens.client.skyblock.event.SkillLevelUpEvent;
import de.vantrex.skysens.client.skyblock.event.SkillXpEvent;
import de.vantrex.skysens.client.skyblock.pet.Pet;
import de.vantrex.skysens.client.skyblock.pet.PetChangeSource;
import de.vantrex.skysens.client.skyblock.pet.PetRarity;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.loader.api.FabricLoader;

import java.util.Arrays;
import java.util.List;

/**
 * {@code /bidev} for testing BI in the offline dev client, where there is no Hypixel Mod API and so no SkyBlock join:
 * {@code join} / {@code quit} fire the SkyBlock join/quit events, {@code record [n]} records test events
 * ({@code dev.test}), {@code status} prints the upload status, {@code extras} fires sample domain events (slayer, dungeon, Diana, pets, ...),
 * {@code coop <profileId> [names]} sets the co-op members the share sync grants (the dev client never sees the co-op
 * tab list widget). Registered only in the development environment.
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
                        .then(ClientCommands.literal("extras").executes(context -> {
                            fireExtras();
                            ClientUtil.sendPrefixed("§7BI dev: fired sample domain events (T010).");
                            return 1;
                        }))
                        .then(ClientCommands.literal("coop")
                                .then(ClientCommands.argument("profileId", StringArgumentType.word())
                                        .executes(context -> coop(recorder,
                                                StringArgumentType.getString(context, "profileId"), ""))
                                        .then(ClientCommands.argument("names", StringArgumentType.greedyString())
                                                .executes(context -> coop(recorder,
                                                        StringArgumentType.getString(context, "profileId"),
                                                        StringArgumentType.getString(context, "names"))))))
                        .then(ClientCommands.literal("status").executes(context -> {
                            ClientUtil.sendPrefixed("§7" + recorder.status().describe());
                            ClientUtil.sendPrefixed("§7Session cache " + TEST_TYPE + ": "
                                    + recorder.cache().total(TEST_TYPE) + ", time.active: "
                                    + recorder.cache().total(EventTypes.TIME_ACTIVE));
                            return 1;
                        }))));
    }

    /** Fires one sample of every domain event the extras recorder listens to, through the real event bus. */
    static void fireExtras() {
        final EventListenerRegistry bus = EventListenerRegistry.REGISTRY;
        bus.fireEvent(new SlayerQuestStartEvent(true));
        bus.fireEvent(new SlayerBossSpawnEvent("Revenant Horror IV"));
        bus.fireEvent(new SlayerQuestEndEvent(SlayerQuestEndEvent.Reason.COMPLETED));
        bus.fireEvent(new DungeonRunCompleteEvent("F7", 540, 310, "S+", 1, null));
        bus.fireEvent(new GriffinBurrowDugEvent(1, 4, false));
        bus.fireEvent(new MythologicalMobSpawnEvent(MythologicalMob.MINOTAUR, false));
        bus.fireEvent(new DianaTreasureEvent("12,345 coins", 12_345L));
        final Pet pet = Pet.ofName("Golden Dragon", PetRarity.LEGENDARY, 100);
        bus.fireEvent(new PetChangeEvent(null, pet, PetChangeSource.CHAT));
        bus.fireEvent(new PetLevelUpEvent(pet.withLevel(101), 100, 101));
        bus.fireEvent(new MiningEventChangeEvent(null, "Gone with the Wind"));
        bus.fireEvent(new GardenVisitorsChangeEvent(1, 5));
        bus.fireEvent(new GardenVisitorsChangeEvent(2, 5));
        bus.fireEvent(new CoopMemberJoinEvent("DevMember"));
        bus.fireEvent(new CoopMemberQuitEvent("DevMember"));
        bus.fireEvent(new CoopMemberAddEvent("DevMember"));
        bus.fireEvent(new CoopMemberRemoveEvent("DevMember"));
        bus.fireEvent(new PlayerDeathEvent("fell into the void"));
        bus.fireEvent(new BitsBalanceEvent(12_345));
        bus.fireEvent(new MotesBalanceEvent(6_789));
        bus.fireEvent(new SkillXpEvent("FARMING", 10.5));
        bus.fireEvent(new SkillLevelUpEvent("FARMING", 15));
        bus.fireEvent(new EssenceGainEvent("WITHER", 120));
        bus.fireEvent(new KuudraRunCompleteEvent(5, 300_000L, null));
    }

    private static int coop(BiRecorder recorder, String profileId, String names) {
        if (!EventValidator.isUuid(profileId)) {
            ClientUtil.sendPrefixed("§cBI dev: the profile id must be a UUID.");
            return 0;
        }
        final List<String> members = Arrays.stream(names.trim().split("\\s+"))
                .filter(name -> !name.isEmpty()).toList();
        recorder.coopShare().setWanted(profileId, members);
        ClientUtil.sendPrefixed("§7BI dev: co-op of " + profileId + " = " + members + " (shared while "
                + "\"Share with Co-op\" is on).");
        return 1;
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
