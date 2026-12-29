package de.vantrex.skysens.client.core.feature;

import de.vantrex.skysens.client.features.activity.ActivityTrackingFeature;
import de.vantrex.skysens.client.features.bazaar.BazaarDisableClickFeature;
import de.vantrex.skysens.client.features.bi.session.SessionGraphFeature;
import de.vantrex.skysens.client.features.chatfilter.ChatSpamFilterFeature;
import de.vantrex.skysens.client.features.chatfilter.CheapDropFeedFeature;
import de.vantrex.skysens.client.features.coins.CoinsTracker;
import de.vantrex.skysens.client.features.diana.DianaTrackerFeature;
import de.vantrex.skysens.client.features.dungeon.KismetAdvisorFeature;
import de.vantrex.skysens.client.features.dungeon.LastRoomAlertFeature;
import de.vantrex.skysens.client.features.dungeon.RunLagReportFeature;
import de.vantrex.skysens.client.features.fishing.tracker.FishingTrackerFeature;
import de.vantrex.skysens.client.features.fishing.trophyfrog.TrophyFrogFeature;
import de.vantrex.skysens.client.features.garden.CropFeverFeature;
import de.vantrex.skysens.client.features.garden.GardenTrackerFeature;
import de.vantrex.skysens.client.features.gemstone.GemstoneSellHintFeature;
import de.vantrex.skysens.client.features.ghost.GhostTrackerFeature;
import de.vantrex.skysens.client.features.macro.MacroFeature;
import de.vantrex.skysens.client.features.mining.fossil.FossilExcavatorFeature;
import de.vantrex.skysens.client.features.mining.loot.MiningLootFeature;
import de.vantrex.skysens.client.features.networth.NetworthDumpFeature;
import de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker;
import de.vantrex.skysens.client.features.trading.TradeTrackingFeature;
import de.vantrex.skysens.client.features.volcano.VolcanoEruptionFeature;
import de.vantrex.skysens.client.features.volcano.WarpMeRequestFeature;
import de.vantrex.skysens.client.features.witch.WitchIngredientFeature;
import de.vantrex.skysens.client.skyblock.bazaar.BazaarTaxTracker;
import de.vantrex.skysens.client.skyblock.compactor.CompactorTracker;
import de.vantrex.skysens.client.skyblock.crimson.CrimsonTracker;
import de.vantrex.skysens.client.skyblock.diana.DianaTracker;
import de.vantrex.skysens.client.skyblock.drop.DropService;
import de.vantrex.skysens.client.skyblock.dungeon.DungeonClassTracker;
import de.vantrex.skysens.client.skyblock.dungeon.map.DungeonMapTracker;
import de.vantrex.skysens.client.skyblock.garden.CropFeverState;
import de.vantrex.skysens.client.skyblock.kuudra.KuudraRunTracker;
import de.vantrex.skysens.client.skyblock.mining.PowderTracker;
import de.vantrex.skysens.client.skyblock.networth.ContainerReader;
import de.vantrex.skysens.client.skyblock.pet.PetTracker;
import de.vantrex.skysens.client.skyblock.player.BitsMotesTracker;
import de.vantrex.skysens.client.skyblock.player.EssenceTracker;
import de.vantrex.skysens.client.skyblock.player.PlayerDeathTracker;
import de.vantrex.skysens.client.skyblock.player.SkillXpTracker;
import de.vantrex.skysens.client.skyblock.reward.RewardBlockService;
import de.vantrex.skysens.client.skyblock.sack.SackTracker;
import de.vantrex.skysens.client.skyblock.player.AfkTracker;
import de.vantrex.skysens.client.skyblock.player.CombatTracker;
import de.vantrex.skysens.client.skyblock.coop.CoopMemberTracker;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.skyblock.party.PartyTracker;
import de.vantrex.skysens.client.skyblock.server.TransferCooldownTracker;
import de.vantrex.skysens.client.skyblock.sidebar.SidebarEventTracker;
import de.vantrex.skysens.client.skyblock.slayer.SlayerTracker;
import de.vantrex.skysens.client.features.bazaar.BazaarHighlightFeature;
import de.vantrex.skysens.client.chatcommand.ChatCommandFeature;
import de.vantrex.skysens.client.features.lootshare.LootShareFeature;
import de.vantrex.skysens.client.features.lootshare.DropProfitFeature;
import de.vantrex.skysens.client.features.patchradar.PatchRadarFeature;
import de.vantrex.skysens.client.features.dungeon.DungeonRunDetector;
import de.vantrex.skysens.client.features.dungeon.DungeonRunStatsFeature;
import de.vantrex.skysens.client.features.dungeon.DungeonNpcProfitFeature;
import de.vantrex.skysens.client.features.dungeon.RewardChestFeature;
import de.vantrex.skysens.client.features.mining.FiletOFortuneNotificationFeature;
import de.vantrex.skysens.client.features.mining.PickaxeAbilityResetNotificationFeature;
import de.vantrex.skysens.client.features.mining.PowderPumpkinBuffNotificationFeature;
import de.vantrex.skysens.client.features.junkhighlight.JunkHighlightFeature;
import de.vantrex.skysens.client.features.visuals.SwingAnimationFeature;
import de.vantrex.skysens.client.features.visuals.fireveil.FireVeilFeature;
import de.vantrex.skysens.client.features.visuals.CameraTweaksFeature;
import de.vantrex.skysens.client.features.visuals.CustomFogFeature;
import de.vantrex.skysens.client.features.visuals.EntityScaleFeature;
import de.vantrex.skysens.client.features.visuals.HideOtherPlayersFeature;
import de.vantrex.skysens.client.features.visuals.OwnNameTagFeature;
import de.vantrex.skysens.client.features.visuals.HeldItemTransformFeature;
import de.vantrex.skysens.client.features.sensitivity.LocationBasedSensitivityFeature;
import de.vantrex.skysens.client.features.sensitivity.ZoneBasedSensitivityFeature;
import de.vantrex.skysens.client.features.bazaar.BazaarOrderTrackingFeature;
import de.vantrex.skysens.client.features.slayer.SlayerTrackingFeature;
import de.vantrex.skysens.client.features.slayer.rng.SlayerRngMeterFeature;
import de.vantrex.skysens.client.skyblock.time.SkyblockEventCalendar;
import lombok.Getter;

@Getter
public class FeatureService {

    @Getter
    private static final FeatureService instance = new FeatureService();

    private final FeatureRegistry featureRegistry = new FeatureRegistry();
    private final RewardChestFeature rewardChestFeature = new RewardChestFeature();

    private FeatureService() {
        this.register();
    }

    public void register() {
        this.featureRegistry.register(new BazaarHighlightFeature());
        this.featureRegistry.register(new BazaarDisableClickFeature());
        this.featureRegistry.register(new SwingAnimationFeature());
        this.featureRegistry.register(new EntityScaleFeature());
        this.featureRegistry.register(new HeldItemTransformFeature());
        this.featureRegistry.register(new CameraTweaksFeature());
        this.featureRegistry.register(new HideOtherPlayersFeature());
        this.featureRegistry.register(new OwnNameTagFeature());
        this.featureRegistry.register(new CustomFogFeature());
        this.featureRegistry.register(FireVeilFeature.getInstance());
        this.featureRegistry.register(new LocationBasedSensitivityFeature());
        this.featureRegistry.register(new ZoneBasedSensitivityFeature());

        this.featureRegistry.register(new FiletOFortuneNotificationFeature());
        this.featureRegistry.register(new PowderPumpkinBuffNotificationFeature());

        this.featureRegistry.register(new PickaxeAbilityResetNotificationFeature());

        this.featureRegistry.register(new ChatCommandFeature());
        this.featureRegistry.register(new LootShareFeature());
        this.featureRegistry.register(new DropProfitFeature());
        this.featureRegistry.register(new PatchRadarFeature());
        this.featureRegistry.register(this.rewardChestFeature);
        this.featureRegistry.register(new ActivityTrackingFeature());
        this.featureRegistry.register(new BazaarOrderTrackingFeature());
        this.featureRegistry.register(new TradeTrackingFeature());
        this.featureRegistry.register(DungeonRunDetector.getInstance());
        this.featureRegistry.register(new DungeonRunStatsFeature());
        this.featureRegistry.register(new RunLagReportFeature());
        this.featureRegistry.register(new SlayerTrackingFeature());
        this.featureRegistry.register(new SlayerRngMeterFeature());
        this.featureRegistry.register(new KismetAdvisorFeature());
        this.featureRegistry.register(new DungeonNpcProfitFeature());
        this.featureRegistry.register(new ChatSpamFilterFeature());
        this.featureRegistry.register(CheapDropFeedFeature.getInstance());
        this.featureRegistry.register(new JunkHighlightFeature());
        this.featureRegistry.register(new TrophyFrogFeature());
        this.featureRegistry.register(new FishingTrackerFeature());
        this.featureRegistry.register(new WitchIngredientFeature());
        this.featureRegistry.register(new VolcanoEruptionFeature());
        this.featureRegistry.register(new WarpMeRequestFeature());
        this.featureRegistry.register(CombatTracker.getInstance());
        this.featureRegistry.register(AfkTracker.getInstance());
        this.featureRegistry.register(ProfileService.getInstance());
        this.featureRegistry.register(SackTracker.getInstance());
        this.featureRegistry.register(DropService.getInstance());
        this.featureRegistry.register(RewardBlockService.getInstance());
        this.featureRegistry.register(new MiningLootFeature());
        this.featureRegistry.register(new FossilExcavatorFeature());
        this.featureRegistry.register(new GardenTrackerFeature());
        this.featureRegistry.register(CropFeverState.getInstance());
        this.featureRegistry.register(new CropFeverFeature());
        this.featureRegistry.register(new GhostTrackerFeature());
        this.featureRegistry.register(PowderTracker.getInstance());
        this.featureRegistry.register(EssenceTracker.getInstance());
        this.featureRegistry.register(KuudraRunTracker.getInstance());
        this.featureRegistry.register(PartyTracker.getInstance());
        this.featureRegistry.register(CoopMemberTracker.getInstance());
        this.featureRegistry.register(SlayerTracker.getInstance());
        this.featureRegistry.register(SlayerProfitTracker.getInstance());
        this.featureRegistry.register(TransferCooldownTracker.getInstance());
        this.featureRegistry.register(PetTracker.getInstance());
        this.featureRegistry.register(NetworthDumpFeature.getInstance());
        this.featureRegistry.register(CrimsonTracker.getInstance());
        this.featureRegistry.register(CompactorTracker.getInstance());
        this.featureRegistry.register(ContainerReader.getInstance());
        this.featureRegistry.register(DungeonClassTracker.getInstance());
        this.featureRegistry.register(DianaTracker.getInstance());
        this.featureRegistry.register(DianaTrackerFeature.getInstance());
        this.featureRegistry.register(SkyblockEventCalendar.getInstance());
        this.featureRegistry.register(SidebarEventTracker.getInstance());
        this.featureRegistry.register(CoinsTracker.getInstance());
        this.featureRegistry.register(PlayerDeathTracker.getInstance());
        this.featureRegistry.register(BitsMotesTracker.getInstance());
        this.featureRegistry.register(SkillXpTracker.getInstance());
        this.featureRegistry.register(new MacroFeature());
        this.featureRegistry.register(new SessionGraphFeature());
        this.featureRegistry.register(BazaarTaxTracker.getInstance());
        this.featureRegistry.register(new GemstoneSellHintFeature());
        this.featureRegistry.register(DungeonMapTracker.getInstance());
        this.featureRegistry.register(new LastRoomAlertFeature());

    }


}
