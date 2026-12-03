package de.vantrex.skysens.client.features.lootshare;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.event.SkysensListener;
import de.vantrex.skysens.client.core.feature.Feature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;

/**
 * Counts the value of every drop for the profit tracker, from the {@link ItemDropEvent} of {@code DropService}: one
 * profit entry per chat drop and per "[Sacks]" summary (not per item). Drops without a known price are left out.
 */
@SkySensFeature
public class DropProfitFeature implements Feature, SkysensListener<ItemDropEvent> {

    public DropProfitFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this, ItemDropEvent.class);
    }

    @Override
    public void handle(ItemDropEvent event) {
        if (!this.isActive()) {
            return;
        }
        double total = 0;
        boolean any = false;
        for (final ItemDrop drop : event.getDrops()) {
            // a slayer quest takes its drops and records them itself, with its cost
            if (SlayerProfitTracker.getInstance().claims(event, drop)) {
                continue;
            }
            if (drop.coins() != null) {
                total += drop.coins();
                any = true;
            }
        }
        if (any) {
            ProfitService.getInstance().record(event.getActivity(), total);
        }
    }

    @Override
    public boolean isActive() {
        return SkysensConfig.getInstance().generalCategory.profitTracker.enabled;
    }

}
