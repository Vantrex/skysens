package de.vantrex.skysens.client.core.feature;

import de.vantrex.skysens.client.features.activity.ActivityTrackingFeature;
import de.vantrex.skysens.client.features.bazaar.BazaarDisableClickFeature;
import de.vantrex.skysens.client.features.chatfilter.CheapDropFeedFeature;
import de.vantrex.skysens.client.features.fishing.trophyfrog.TrophyFrogFeature;
import de.vantrex.skysens.client.features.volcano.VolcanoEruptionFeature;
import de.vantrex.skysens.client.features.volcano.WarpMeRequestFeature;
import de.vantrex.skysens.client.features.witch.WitchIngredientFeature;
import de.vantrex.skysens.client.skyblock.sack.SackTracker;
import de.vantrex.skysens.client.skyblock.player.AfkTracker;
import de.vantrex.skysens.client.skyblock.player.CombatTracker;
import de.vantrex.skysens.client.skyblock.coop.CoopMemberTracker;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.skyblock.party.PartyTracker;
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
        this.featureRegistry.register(new de.vantrex.skysens.client.features.trading.TradeTrackingFeature());
        this.featureRegistry.register(DungeonRunDetector.getInstance());
        this.featureRegistry.register(new DungeonRunStatsFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.dungeon.RunLagReportFeature());
        this.featureRegistry.register(new SlayerTrackingFeature());
        this.featureRegistry.register(new SlayerRngMeterFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.dungeon.KismetAdvisorFeature());
        this.featureRegistry.register(new DungeonNpcProfitFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.chatfilter.ChatSpamFilterFeature());
        this.featureRegistry.register(CheapDropFeedFeature.getInstance());
        this.featureRegistry.register(new JunkHighlightFeature());
        this.featureRegistry.register(new TrophyFrogFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.fishing.tracker.FishingTrackerFeature());
        this.featureRegistry.register(new WitchIngredientFeature());
        this.featureRegistry.register(new VolcanoEruptionFeature());
        this.featureRegistry.register(new WarpMeRequestFeature());
        this.featureRegistry.register(CombatTracker.getInstance());
        this.featureRegistry.register(AfkTracker.getInstance());
        this.featureRegistry.register(ProfileService.getInstance());
        this.featureRegistry.register(SackTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.drop.DropService.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.reward.RewardBlockService.getInstance());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.mining.loot.MiningLootFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.mining.fossil.FossilExcavatorFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.garden.GardenTrackerFeature());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.garden.CropFeverState.getInstance());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.garden.CropFeverFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.ghost.GhostTrackerFeature());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.mining.PowderTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.player.EssenceTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.kuudra.KuudraRunTracker.getInstance());
        this.featureRegistry.register(PartyTracker.getInstance());
        this.featureRegistry.register(CoopMemberTracker.getInstance());
        this.featureRegistry.register(SlayerTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.server.TransferCooldownTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.pet.PetTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.features.networth.NetworthDumpFeature.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.crimson.CrimsonTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.compactor.CompactorTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.networth.ContainerReader.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.dungeon.DungeonClassTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.diana.DianaTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.features.diana.DianaTrackerFeature.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.time.SkyblockEventCalendar.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.sidebar.SidebarEventTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.features.coins.CoinsTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.player.PlayerDeathTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.player.BitsMotesTracker.getInstance());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.player.SkillXpTracker.getInstance());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.macro.MacroFeature());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.bi.session.SessionGraphFeature());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.bazaar.BazaarTaxTracker.getInstance());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.gemstone.GemstoneSellHintFeature());
        this.featureRegistry.register(de.vantrex.skysens.client.skyblock.dungeon.map.DungeonMapTracker.getInstance());
        this.featureRegistry.register(new de.vantrex.skysens.client.features.dungeon.LastRoomAlertFeature());

    }


}
