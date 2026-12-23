package de.vantrex.skysens.client.skyblock.dungeon.map;

/** A door between two dungeon rooms, by its colour on the dungeon map. */
public enum DungeonDoorType {
    NORMAL,
    /** Black, needs a Wither Key. */
    WITHER,
    /** Red, the door to the blood room, needs the Blood Key. */
    BLOOD;

    static final byte WITHER_COLOR = 119;

    static DungeonDoorType fromMapColor(byte color) {
        if (color == WITHER_COLOR) {
            return WITHER;
        }
        return color == DungeonRoomType.BLOOD.mapColor() ? BLOOD : NORMAL;
    }
}
