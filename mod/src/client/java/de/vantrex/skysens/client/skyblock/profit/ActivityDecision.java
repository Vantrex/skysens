package de.vantrex.skysens.client.skyblock.profit;

import org.jetbrains.annotations.Nullable;

/**
 * The order in which {@link ProfitService#detectActivity()} picks an activity from its signals. Pure, unit tested.
 */
public final class ActivityDecision {

    private ActivityDecision() {
    }

    /**
     * Diana first, then a slayer quest that is being worked on (not one that only sits on the sidebar), then fishing;
     * null if none of them, then the island decides.
     *
     * @param diana           {@code DianaTracker.isDoingDiana()}
     * @param slayerProgressing {@code SlayerTracker.isQuestProgressing()}
     * @param fishing         {@code FishingActivity.isActive()}
     */
    public static @Nullable String activity(boolean diana, boolean slayerProgressing, boolean fishing) {
        if (diana) {
            return ProfitService.DIANA;
        }
        if (slayerProgressing) {
            return ProfitService.SLAYER;
        }
        if (fishing) {
            return ProfitService.FISHING;
        }
        return null;
    }

}
