package de.vantrex.skysens.client.features.fishing.tracker;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.event.SkysensListener;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.drop.DropService;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.fishing.FishingActivity;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.OptionalDouble;

/**
 * SkySens' own fishing tracker (T024), the fishing part of {@code !profit} and BI instead of SkyHanni's.
 * <ul>
 *     <li>Sea creature, coin treasure, trophy fish and fillet lines are read from the raw chat hook (chat stacking mods
 *     can't merge repeats) through {@link FishingLineParser}.</li>
 *     <li>Treasure items and every drop while fishing come from the shared drop pipeline: this listens to
 *     {@link ItemDropEvent} and never reads chat or sacks for them, so nothing is counted twice. Their profit is
 *     booked by {@code DropProfitFeature} under {@link ProfitService#FISHING}, because {@link FishingActivity} makes
 *     {@code ProfitService.detectActivity()} report it.</li>
 *     <li>Profit booked here: coin treasure, and the Magmafish value of a fillet. A trophy fish itself has no value
 *     until it is filleted (the yield differs per fish and tier), so its profit is the fillet's.</li>
 * </ul>
 * Only on SkyBlock, client thread. Recorded BI events are listed in {@code docs/architecture/bi.md#fishing-t024}.
 */
@SkySensFeature
public class FishingTrackerFeature implements RawGameMessageListeningFeature, SkysensListener<ItemDropEvent> {

    private static final String KIND_SEA_CREATURE = "SEA_CREATURE";
    private static final String KIND_TREASURE = "TREASURE";
    private static final String COINS_KEY = "COINS";
    private static final String UNKNOWN_KEY = "UNKNOWN";

    public FishingTrackerFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this, ItemDropEvent.class);
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text != null) {
            FishingLineParser.parse(text).ifPresent(this::onLine);
        }
    }

    /** Package-visible for the dev driver. */
    void onLine(FishingLine line) {
        FishingActivity.touch();
        switch (line) {
            case FishingLine.SeaCreature creature -> this.recordCreature(creature.name(), creature.name(), creature.doubleHook());
            case FishingLine.UnknownDoubleHook unknown -> {
                ClientUtil.sendDebug("Fishing: unknown double hook line: " + unknown.text());
                this.recordCreature(UNKNOWN_KEY, unknown.text(), true);
            }
            case FishingLine.TrophyFish trophy -> BiRecorder.getInstance().record(BiEvent.delta(EventTypes.FISHING_TROPHY)
                    .key(ItemIdUtil.toId(trophy.name())).amount(1)
                    .attribute(AttributeKeys.TIER, trophy.tier())
                    .attribute(AttributeKeys.ITEM, trophy.name()));
            case FishingLine.CoinsTreasure coins -> {
                BiRecorder.getInstance().record(BiEvent.delta(EventTypes.FISHING_CATCH).key(COINS_KEY).amount(1)
                        .coins(coins.coins())
                        .attribute(AttributeKeys.KIND, KIND_TREASURE)
                        .attribute(AttributeKeys.RARITY, coins.rank()));
                ProfitService.getInstance().record(ProfitService.FISHING, coins.coins());
            }
            case FishingLine.Fillet fillet -> this.onFillet(fillet);
        }
    }

    private void recordCreature(String key, String display, boolean doubleHook) {
        final BiEvent event = BiEvent.delta(EventTypes.FISHING_CATCH)
                .key(ItemIdUtil.toId(key)).amount(doubleHook ? 2 : 1)
                .attribute(AttributeKeys.KIND, KIND_SEA_CREATURE)
                .attribute(AttributeKeys.ITEM, display);
        if (doubleHook) {
            event.attribute(AttributeKeys.DOUBLE, "true");
        }
        BiRecorder.getInstance().record(event);
    }

    /** The Magmafish of a fillet are the trophy fish's value, booked now; they aren't a drop if a sack summary lists them. */
    private void onFillet(FishingLine.Fillet fillet) {
        double value = 0;
        boolean priced = false;
        for (final FishingLine.Yield yield : fillet.yields()) {
            DropService.getInstance().expectInSacks(yield.name(), yield.amount());
            final OptionalDouble price = DropValues.value(yield.name(), yield.amount());
            if (price.isPresent()) {
                value += price.getAsDouble();
                priced = true;
            }
        }
        final BiEvent event = BiEvent.delta(EventTypes.FISHING_FILLET).key("TROPHY_FISH").amount(fillet.fish());
        if (priced) {
            event.coins(value);
        }
        BiRecorder.getInstance().record(event);
        if (priced && value != 0) {
            ProfitService.getInstance().record(ProfitService.FISHING, value);
        }
    }

    /** Treasure items: one {@code fishing.catch} per catch line. Their coins are on the {@code drop.item}. */
    @Override
    public void handle(ItemDropEvent event) {
        if (event.getChat() == null || event.getChat().signal() != DropSignal.TREASURE) {
            return;
        }
        FishingActivity.touch();
        final String rank = event.getChat().prefix().replace(" CATCH!", "");
        for (final ItemDrop drop : event.getDrops()) {
            BiRecorder.getInstance().record(BiEvent.delta(EventTypes.FISHING_CATCH).key(drop.id()).amount(drop.amount())
                    .attribute(AttributeKeys.KIND, KIND_TREASURE)
                    .attribute(AttributeKeys.RARITY, rank));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
