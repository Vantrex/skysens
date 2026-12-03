package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;

/**
 * Records one {@code drop.item} per drop of an {@link ItemDropEvent}, the only place that records drops: the drop
 * pipeline ({@code DropService}) already made sure every physical drop is reported once. Registered once from
 * {@link BiRecorder#init()}. See {@code docs/architecture/bi.md#drops-t027}.
 */
final class BiDropRecorder {

    private final BiRecorder recorder;

    BiDropRecorder(BiRecorder recorder) {
        this.recorder = recorder;
    }

    void register() {
        EventListenerRegistry.REGISTRY.registerListener(this::onDrops, ItemDropEvent.class);
    }

    private void onDrops(ItemDropEvent event) {
        for (final ItemDrop drop : event.getDrops()) {
            // a slayer quest that claims the drop is its activity, with the boss it was for
            final boolean slayer = SlayerProfitTracker.getInstance().claims(event, drop);
            final String slayerBoss = slayer ? SlayerProfitTracker.getInstance().claimedBossKey(event, drop) : null;
            final String activity = slayer ? SlayerProfitTracker.ACTIVITY : event.getActivity();
            final BiEvent bi = BiEvent.delta(EventTypes.DROP_ITEM).key(drop.id()).amount(drop.amount())
                    .attribute(AttributeKeys.RARITY, rarity(drop))
                    .attribute(AttributeKeys.MAGIC_FIND, drop.magicFind())
                    .attribute(AttributeKeys.ACTIVITY, activity)
                    .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(activity))
                    .attribute(AttributeKeys.SLAYER_BOSS, slayerBoss)
                    .attribute(AttributeKeys.SIGNAL, drop.signal().name());
            if (drop.coins() != null) {
                bi.coins(drop.coins());
            }
            this.recorder.record(bi);
        }
    }

    /** As recorded before the drop pipeline: the tier name, {@code PET} for pet drops, null otherwise. */
    private static String rarity(ItemDrop drop) {
        if (drop.signal() == DropSignal.PET_DROP) {
            return "PET";
        }
        return drop.tier() == null ? null : drop.tier().name();
    }

}
