package de.vantrex.skysens.client.skyblock.dungeon.map;

import org.jetbrains.annotations.Nullable;

/** The kind of a dungeon room, as Hypixel colours it on the dungeon map (map colour ids). */
public enum DungeonRoomType {
    ENTRANCE((byte) 30),
    NORMAL((byte) 63),
    BLOOD((byte) 18),
    MINIBOSS((byte) 74),
    PUZZLE((byte) 66),
    TRAP((byte) 62),
    FAIRY((byte) 82);

    private final byte mapColor;

    DungeonRoomType(byte mapColor) {
        this.mapColor = mapColor;
    }

    public byte mapColor() {
        return this.mapColor;
    }

    /** The room type drawn in this map colour, null for empty map, unexplored (grey) rooms and anything else. */
    public static @Nullable DungeonRoomType fromMapColor(byte color) {
        for (final DungeonRoomType type : values()) {
            if (type.mapColor == color) {
                return type;
            }
        }
        return null;
    }
}
