package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.DropValues;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.event.RewardBlockEvent;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.client.util.ItemUtil;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * SkySens' own Garden tracker (T028), next to the crops that the drop pipeline books under "Garden":
 * <ul>
 *     <li>Pest kills: one {@code garden.pest} per kill, from the pest loot chat drops ({@link DropSignal#PEST}) and
 *     {@link PestKills}. The loot's value is booked by {@code DropProfitFeature} under "Pests"; no purse coins.</li>
 *     <li>Accepted visitor offers: the required items are read from the visitor's menu while it is open (the player
 *     opened it), the rewards from the "OFFER ACCEPTED" block; one {@code garden.visitor.accepted} and one "Garden"
 *     profit entry (rewards minus required items, {@link VisitorValue}).</li>
 * </ul>
 * Read-only: nothing is clicked or sent. Client thread.
 */
@SkySensFeature
public class GardenTrackerFeature implements AfterTickFeature {

    /** The "Accept Offer" button of a visitor's menu. */
    private static final int ACCEPT_SLOT = 29;
    private static final String ACCEPT_OFFER = "Accept Offer";
    private static final int MENU_EVERY_TICKS = 10;
    /** An offer read longer ago than this is not used for an "OFFER ACCEPTED". */
    private static final long OFFER_MAX_AGE_MS = 30 * 60_000L;

    private record SeenOffer(VisitorOffer offer, long timeMs) {
    }

    private final Map<String, SeenOffer> offers = new HashMap<>();
    private int ticks;

    public GardenTrackerFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this::onDrop, ItemDropEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(this::onRewardBlock, RewardBlockEvent.class);
    }

    private void onDrop(ItemDropEvent event) {
        final ChatDrop chat = event.getChat();
        if (chat == null || chat.signal() != DropSignal.PEST) {
            return;
        }
        final String pest = ItemIdUtil.toId(chat.text());
        if (!PestKills.isKill(pest, chat.id())) {
            return;
        }
        BiRecorder.getInstance().record(BiEvent.mark(EventTypes.GARDEN_PEST).key(pest).amount(1)
                .attribute(AttributeKeys.ACTIVITY, ProfitService.PESTS)
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(ProfitService.PESTS)));
    }

    private void onRewardBlock(RewardBlockEvent event) {
        final RewardBlock block = event.getBlock();
        if (block.kind() != RewardBlock.Kind.VISITOR || block.detail() == null) {
            return;
        }
        final SeenOffer seen = this.offers.remove(block.detail());
        final VisitorOffer offer = seen != null && System.currentTimeMillis() - seen.timeMs() <= OFFER_MAX_AGE_MS
                ? seen.offer() : null;
        final VisitorValue value = VisitorValue.of(block, offer, DropValues::value);
        final BiEvent bi = BiEvent.delta(EventTypes.GARDEN_VISITOR_ACCEPTED).key(ItemIdUtil.toId(block.detail())).amount(1)
                .coins(value.profit())
                .attribute(AttributeKeys.RARITY, block.rarity())
                .attribute(AttributeKeys.REVENUE, String.valueOf(Math.round(value.revenue())))
                .attribute(AttributeKeys.COST, String.valueOf(Math.round(value.cost())))
                .attribute(AttributeKeys.UNPRICED, String.valueOf(value.unpriced()))
                .attribute(AttributeKeys.ACTIVITY, ProfitService.GARDEN)
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(ProfitService.GARDEN));
        if (!value.costKnown()) {
            bi.attribute(AttributeKeys.COST_KNOWN, "false");
        }
        if (value.copper() > 0) {
            bi.attribute(AttributeKeys.COPPER, String.valueOf(value.copper()));
        }
        if (value.bits() > 0) {
            bi.attribute(AttributeKeys.BITS, String.valueOf(value.bits()));
        }
        BiRecorder.getInstance().record(bi);
        if (value.profit() != 0) {
            ProfitService.getInstance().record(ProfitService.GARDEN, value.profit());
        }
    }

    @Override
    public void afterTick() {
        if (++this.ticks % MENU_EVERY_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()
                || LocationService.getInstance().getCurrentLocation() != SkyblockLocationEnum.THE_GARDEN) {
            return;
        }
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container) || container.getMenu().slots.size() <= ACCEPT_SLOT) {
            return;
        }
        final Slot slot = container.getMenu().slots.get(ACCEPT_SLOT);
        final ItemStack button = slot.getItem();
        if (button.isEmpty() || !ACCEPT_OFFER.equals(de.vantrex.skysens.client.util.ChatUtil.strip(button.getHoverName().getString()).trim())) {
            return;
        }
        final VisitorOffer offer = VisitorOffer.parse(ItemUtil.strippedLore(button));
        if (offer != null) {
            // the menu's title is the visitor's name, as in "OFFER ACCEPTED with <name> (<rarity>)"
            this.offers.put(de.vantrex.skysens.client.util.ChatUtil.strip(screen.getTitle().getString()).trim(),new SeenOffer(offer, System.currentTimeMillis()));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
