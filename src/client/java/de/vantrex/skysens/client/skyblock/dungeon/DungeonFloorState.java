package de.vantrex.skysens.client.skyblock.dungeon;

import org.jetbrains.annotations.Nullable;

/** The floor of the current (or last) dungeon instance ("F7", "M7"), null outside of floors (e.g. Entrance). */
public final class DungeonFloorState {

    private static volatile @Nullable String currentFloor;

    private DungeonFloorState() {
    }

    public static void setCurrentFloor(@Nullable String floor) {
        currentFloor = floor;
    }

    public static @Nullable String getCurrentFloor() {
        return currentFloor;
    }
}
