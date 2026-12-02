package de.vantrex.skysens.client.features.mining.fossil;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.event.SkysensListener;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.event.RewardBlockEvent;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.location.zone.DwarvenMinesZoneEnum;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.OptionalDouble;

/**
 * SkySens' own Fossil Excavator tracker (T037), replacing SkyHanni's of the same name. One {@code fossil.excavation}
 * per "EXCAVATION COMPLETE" reward block (read by {@code RewardBlockService}) and per "You didn't find anything. Maybe
 * next time!" line, only in the Fossil Research Center. The value is {@link FossilExcavationValue}; the profit goes to
 * the activity "Fossil Excavator". The formats are SkyHanni's, not captured in the user's logs yet. Client thread.
 */
@SkySensFeature
public class FossilExcavatorFeature implements RawGameMessageListeningFeature, SkysensListener<RewardBlockEvent> {

    static final String KEY = "EXCAVATION";
    /** The chat line of an excavation without loot (SkyHanni's regex, colour code stripped). */
    static final String EMPTY_LINE = "You didn't find anything. Maybe next time!";

    private static final FossilExcavationValue.Prices PRICES = new FossilExcavationValue.Prices() {
        @Override
        public @NotNull OptionalDouble item(@NotNull String name, int amount) {
            return DropValues.value(name, amount);
        }

        @Override
        public @NotNull OptionalDouble id(@NotNull String id) {
            return ItemPriceService.getInstance().getPriceById(id);
        }
    };

    public FossilExcavatorFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this, RewardBlockEvent.class);
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text != null && text.trim().equals(EMPTY_LINE) && inFossilResearchCenter()) {
            record(FossilExcavationValue.nothing(PRICES));
        }
    }

    @Override
    public void handle(RewardBlockEvent event) {
        final RewardBlock block = event.getBlock();
        if (block.kind() == RewardBlock.Kind.EXCAVATION && inFossilResearchCenter()) {
            record(FossilExcavationValue.of(block, PRICES));
        }
    }

    private static void record(FossilExcavationValue value) {
        final BiEvent bi = BiEvent.delta(EventTypes.FOSSIL_EXCAVATION).key(KEY).amount(1).coins(value.profit())
                .attribute(AttributeKeys.REVENUE, String.valueOf(Math.round(value.revenue())))
                .attribute(AttributeKeys.COST, String.valueOf(Math.round(value.cost())))
                .attribute(AttributeKeys.UNPRICED, String.valueOf(value.unpriced()))
                .attribute(AttributeKeys.FOSSIL_DUST, String.valueOf(value.dust()))
                .attribute(AttributeKeys.POWDER, value.powder())
                .attribute(AttributeKeys.LOOT, value.loot().isEmpty() ? null : value.loot())
                .attribute(AttributeKeys.ACTIVITY, ProfitService.FOSSIL_EXCAVATOR)
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(ProfitService.FOSSIL_EXCAVATOR))
                .attribute(AttributeKeys.PRICE_SOURCE, ItemPriceService.getInstance().getIdPriceSource());
        if (value.empty()) {
            bi.attribute(AttributeKeys.EMPTY, "true");
        }
        if (!value.costKnown()) {
            bi.attribute(AttributeKeys.COST_KNOWN, "false");
        }
        BiRecorder.getInstance().record(bi);
        if (value.profit() != 0) {
            ProfitService.getInstance().record(ProfitService.FOSSIL_EXCAVATOR, value.profit());
        }
    }

    private static boolean inFossilResearchCenter() {
        final LocationService locations = LocationService.getInstance();
        return locations.getCurrentLocation() == SkyblockLocationEnum.DWARVEN_MINES && locations.getCurrentZone() != null
                && locations.getCurrentZone().getZoneEnum() == DwarvenMinesZoneEnum.FOSSIL_RESEARCH_CENTER;
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
