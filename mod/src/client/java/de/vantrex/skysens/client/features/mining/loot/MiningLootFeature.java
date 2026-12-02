package de.vantrex.skysens.client.features.mining.loot;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.event.SkysensListener;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.event.RewardBlockEvent;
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
 * SkySens' own mining loot tracker (T028): Crystal Hollows treasure chests, Crystal Nucleus loot bundles and Glacite
 * Mineshaft corpses, from their {@link RewardBlockEvent}. Each block is one {@code drop.chest} (key
 * {@code CHEST_LOCKPICKED}, {@code CRYSTAL_NUCLEUS}, {@code TUNGSTEN_CORPSE}, ...; coins = revenue - cost, as for
 * dungeon and Kuudra chests) and one profit entry for "Mining", "Crystal Nucleus" or "Corpses". How a block is valued
 * is {@link MiningLootValue}. Client thread.
 */
@SkySensFeature
public class MiningLootFeature implements RawGameMessageListeningFeature, SkysensListener<RewardBlockEvent> {

    /** The Resourceful HotM perk (SkyHanni's {@code CorpseLoot}, not in the user's logs): the corpse's key was kept. */
    static final String KEY_SAVED_LINE = "LUCKY! Your Resourceful perk saved your key from being consumed!";
    /** How long before a corpse's loot the "LUCKY!" line counts for it. */
    private static final long KEY_SAVED_WINDOW_MS = 10_000L;

    private static final MiningLootValue.Prices PRICES = new MiningLootValue.Prices() {
        @Override
        public @NotNull OptionalDouble item(@NotNull String name, int amount) {
            return DropValues.value(name, amount);
        }

        @Override
        public @NotNull OptionalDouble id(@NotNull String id) {
            return ItemPriceService.getInstance().getPriceById(id);
        }
    };

    private long keySavedMs;

    public MiningLootFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this, RewardBlockEvent.class);
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text != null && text.trim().equals(KEY_SAVED_LINE)) {
            this.keySavedMs = System.currentTimeMillis();
        }
    }

    @Override
    public void handle(RewardBlockEvent event) {
        final RewardBlock block = event.getBlock();
        final boolean keySaved = block.kind() == RewardBlock.Kind.CORPSE
                && System.currentTimeMillis() - this.keySavedMs <= KEY_SAVED_WINDOW_MS;
        final MiningLootValue value = MiningLootValue.of(block, keySaved, PRICES);
        if (value == null) {
            return;
        }
        if (keySaved) {
            this.keySavedMs = 0;
        }
        final BiEvent bi = BiEvent.delta(EventTypes.DROP_CHEST).key(value.key()).amount(1).coins(value.profit())
                .attribute(AttributeKeys.REVENUE, String.valueOf(Math.round(value.revenue())))
                .attribute(AttributeKeys.COST, String.valueOf(Math.round(value.cost())))
                .attribute(AttributeKeys.CHEST, chestName(block))
                .attribute(AttributeKeys.UNPRICED, String.valueOf(value.unpriced()))
                .attribute(AttributeKeys.ACTIVITY, value.activity())
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(value.activity()))
                .attribute(AttributeKeys.POWDER, value.powder())
                .attribute(AttributeKeys.PRICE_SOURCE, ItemPriceService.getInstance().getIdPriceSource());
        if (!value.costKnown()) {
            bi.attribute(AttributeKeys.COST_KNOWN, "false");
        }
        if (keySaved) {
            bi.attribute(AttributeKeys.KEY_SAVED, "true");
        }
        if (value.essence() != null) {
            bi.attribute(AttributeKeys.ESSENCE, value.essence());
            bi.attribute(AttributeKeys.ESSENCE_VALUE, String.valueOf(Math.round(value.essenceValue())));
        }
        BiRecorder.getInstance().record(bi);
        if (value.profit() != 0) {
            ProfitService.getInstance().record(value.activity(), value.profit());
        }
    }

    private static String chestName(RewardBlock block) {
        return switch (block.kind()) {
            case CHEST_LOCKPICKED -> "Treasure Chest";
            case CRYSTAL_NUCLEUS -> "Crystal Nucleus Loot Bundle";
            case CORPSE -> block.detail() + " Corpse";
            case VISITOR -> "Visitor";
            case EXCAVATION -> "Fossil Excavation";
        };
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
