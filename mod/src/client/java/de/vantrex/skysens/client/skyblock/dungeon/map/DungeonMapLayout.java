package de.vantrex.skysens.client.skyblock.dungeon.map;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The rooms and doors of a Catacombs instance as far as the dungeon map shows them, read from the map's pixels.
 * <p>
 * A dungeon is a grid of at most 6x6 tiles. A tile is index {@code x + 6 * z}; a room covers one or more tiles (1x1, 1x2,
 * 1x3, 1x4, 2x2, L). In the world, tile {@code (x, z)} spans the blocks {@code -201 + 32 * x} to {@code -170 + 32 * x}
 * (same for z), see {@link #tileAt(double, double)}. On the map a tile is a square of {@link MapGrid#roomSize()} pixels
 * (16, or 18 on the small floors) with a 4 pixel gap; a door is a short line in the middle of the gap between two tiles,
 * two tiles of the same room are joined over the whole gap width. Room size and grid offset come from the entrance.
 */
public final class DungeonMapLayout {

    public static final int GRID = 6;
    public static final int TILES = GRID * GRID;
    private static final int MAP_SIZE = 128;
    private static final byte EMPTY = 0;
    /** Pixels between two tiles on the map. */
    private static final int SPACING = 4;
    /** World x/z of the north-west corner of tile (0, 0), and the size of a tile in blocks. */
    private static final int WORLD_ORIGIN = -201;
    private static final int WORLD_TILE = 32;

    /** A door on the map between the tiles {@code from} and {@code to} (east or south neighbour of {@code from}). */
    public record Door(int from, int to, DungeonDoorType type) {
    }

    /** Where the tile grid sits on the map: the pixel of tile (0, 0)'s corner and the size of a tile. */
    public record MapGrid(int roomSize, int startX, int startZ) {

        /**
         * Finds the grid from the entrance room: the first row of entrance-green pixels that is a full tile wide is
         * the entrance's top edge, its length is the room size and its position modulo the tile pitch the offset of
         * the grid. Null while the map shows no entrance (not a dungeon map, or not drawn yet).
         */
        public static @Nullable MapGrid find(byte[] colors) {
            if (!isDungeonMap(colors)) {
                return null;
            }
            final byte entrance = DungeonRoomType.ENTRANCE.mapColor();
            for (int index = 0; index < colors.length; index++) {
                if (colors[index] != entrance) {
                    continue;
                }
                int end = index;
                while (end < colors.length && colors[end] == entrance && end / MAP_SIZE == index / MAP_SIZE) {
                    end++;
                }
                final int length = end - index;
                if (length == 16 || length == 18) {
                    final int pitch = length + SPACING;
                    // a tile can't start at the map's very edge: offset 0 means the grid starts one pitch in (Entrance/F1)
                    final int startX = (index % MAP_SIZE) % pitch;
                    final int startZ = (index / MAP_SIZE) % pitch;
                    return new MapGrid(length, startX == 0 ? pitch : startX, startZ == 0 ? pitch : startZ);
                }
                index = end - 1;
            }
            return null;
        }

        int pitch() {
            return this.roomSize + SPACING;
        }
    }

    private final @Nullable DungeonRoomType[] types;
    /** The room id (smallest tile index of the room) per tile, -1 where the map shows no room. */
    private final int[] roomOf;
    private final List<Door> doors;

    private DungeonMapLayout(@Nullable DungeonRoomType[] types, int[] roomOf, List<Door> doors) {
        this.types = types;
        this.roomOf = roomOf;
        this.doors = doors;
    }

    /** Whether the colours look like the dungeon map (a full 128x128 map with an empty top-left corner). */
    public static boolean isDungeonMap(byte[] colors) {
        return colors.length >= MAP_SIZE * MAP_SIZE && colors[0] == EMPTY;
    }

    /** Reads the rooms and doors from the map's colours. */
    public static DungeonMapLayout parse(byte[] colors, MapGrid grid) {
        final DungeonRoomType[] types = new DungeonRoomType[TILES];
        final int half = grid.roomSize() / 2;
        final int gap = grid.roomSize() + SPACING / 2;
        final List<Door> doors = new ArrayList<>();
        final int[] parent = new int[TILES];
        for (int tile = 0; tile < TILES; tile++) {
            parent[tile] = tile;
            types[tile] = DungeonRoomType.fromMapColor(pixel(colors, originX(grid, tile), originZ(grid, tile)));
        }
        for (int tile = 0; tile < TILES; tile++) {
            final int x = originX(grid, tile);
            final int z = originZ(grid, tile);
            if (tile % GRID < GRID - 1) {
                // east neighbour: joined over the whole gap (same room), or a door in its middle
                link(colors, types, parent, doors, tile, tile + 1, pixel(colors, x + gap, z),
                        pixel(colors, x + gap, z + half), pixel(colors, x + gap, z + half - SPACING));
            }
            if (tile / GRID < GRID - 1) {
                link(colors, types, parent, doors, tile, tile + GRID, pixel(colors, x, z + gap),
                        pixel(colors, x + half, z + gap), pixel(colors, x + half - SPACING, z + gap));
            }
        }
        final int[] roomOf = new int[TILES];
        for (int tile = 0; tile < TILES; tile++) {
            roomOf[tile] = types[tile] == null ? -1 : find(parent, tile);
        }
        return new DungeonMapLayout(types, roomOf, Collections.unmodifiableList(doors));
    }

    private static void link(byte[] colors, @Nullable DungeonRoomType[] types, int[] parent, List<Door> doors,
                             int from, int to, byte corner, byte door, byte doorSide) {
        if (types[from] != null && types[from] == types[to] && corner != EMPTY) {
            // union: the smaller tile index stays the root, so a room's id is its first tile
            final int a = find(parent, from);
            final int b = find(parent, to);
            parent[Math.max(a, b)] = Math.min(a, b);
        } else if (door != EMPTY && doorSide == EMPTY) {
            doors.add(new Door(from, to, DungeonDoorType.fromMapColor(door)));
        }
    }

    private static int find(int[] parent, int tile) {
        int root = tile;
        while (parent[root] != root) {
            root = parent[root];
        }
        return root;
    }

    private static int originX(MapGrid grid, int tile) {
        return grid.startX() + (tile % GRID) * grid.pitch();
    }

    private static int originZ(MapGrid grid, int tile) {
        return grid.startZ() + (tile / GRID) * grid.pitch();
    }

    private static byte pixel(byte[] colors, int x, int z) {
        return x >= 0 && x < MAP_SIZE && z >= 0 && z < MAP_SIZE ? colors[z * MAP_SIZE + x] : EMPTY;
    }

    /** The tile at these world coordinates, -1 outside the room grid (e.g. in the boss room). */
    public static int tileAt(double worldX, double worldZ) {
        final int x = Math.floorDiv((int) Math.floor(worldX) - WORLD_ORIGIN, WORLD_TILE);
        final int z = Math.floorDiv((int) Math.floor(worldZ) - WORLD_ORIGIN, WORLD_TILE);
        return x >= 0 && x < GRID && z >= 0 && z < GRID ? x + GRID * z : -1;
    }

    /** The type of the room on this tile, null where the map shows none (empty or unexplored). */
    public @Nullable DungeonRoomType typeAt(int tile) {
        return tile >= 0 && tile < TILES ? this.types[tile] : null;
    }

    /** The id of the room on this tile (its smallest tile index), -1 where the map shows none. */
    public int roomAt(int tile) {
        return tile >= 0 && tile < TILES ? this.roomOf[tile] : -1;
    }

    /** The tiles of the room with this id. */
    public List<Integer> tilesOf(int room) {
        final List<Integer> tiles = new ArrayList<>();
        for (int tile = 0; tile < TILES; tile++) {
            if (room >= 0 && this.roomOf[tile] == room) {
                tiles.add(tile);
            }
        }
        return tiles;
    }

    public List<Door> doors() {
        return this.doors;
    }

    /**
     * The rooms that connect directly to the blood room, through the blood door. The blood side of a door is the tile
     * coloured as blood room; when the map draws the red door but not the blood room yet, it is the side the map shows
     * no room on.
     */
    public Set<Integer> roomsNextToBlood() {
        final Set<Integer> rooms = new HashSet<>();
        for (final Door door : this.doors) {
            final DungeonRoomType from = this.types[door.from()];
            final DungeonRoomType to = this.types[door.to()];
            if (from == DungeonRoomType.BLOOD && to != null && to != DungeonRoomType.BLOOD) {
                rooms.add(this.roomOf[door.to()]);
            } else if (to == DungeonRoomType.BLOOD && from != null && from != DungeonRoomType.BLOOD) {
                rooms.add(this.roomOf[door.from()]);
            } else if (door.type() == DungeonDoorType.BLOOD && (from == null) != (to == null)) {
                rooms.add(this.roomOf[from == null ? door.to() : door.from()]);
            }
        }
        return rooms;
    }
}
