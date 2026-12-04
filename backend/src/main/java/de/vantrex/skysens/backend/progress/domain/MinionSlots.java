package de.vantrex.skysens.backend.progress.domain;

/**
 * Minion slots from the number of unique minions crafted (before community upgrades). Hypixel's API has no list of
 * these thresholds; they are the SkyBlock wiki's table ("Minion", section "Minion slots"), 5 slots at 0 uniques up to
 * 26 at 650. Unverified against the game by SkySens: if Hypixel changes them, change this table.
 */
public final class MinionSlots {

    /** Unique minions needed for slot 5, 6, 7, ... (index 0 = 5 slots). */
    private static final int[] UNIQUES_FOR_SLOT = {0, 5, 15, 30, 50, 75, 100, 125, 150, 175, 200, 225, 250, 275, 300,
            350, 400, 450, 500, 550, 600, 650};
    private static final int BASE_SLOTS = 5;

    private MinionSlots() {
    }

    /** Slots for {@code unique} crafted uniques. */
    public static int slots(int unique) {
        int slots = BASE_SLOTS;
        for (int i = 1; i < UNIQUES_FOR_SLOT.length; i++) {
            if (unique >= UNIQUES_FOR_SLOT[i]) {
                slots = BASE_SLOTS + i;
            }
        }
        return slots;
    }

    /** Unique count of the next slot, or {@code null} at the last one. */
    public static Integer nextSlotAt(int unique) {
        for (int threshold : UNIQUES_FOR_SLOT) {
            if (threshold > unique) {
                return threshold;
            }
        }
        return null;
    }
}
