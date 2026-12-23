package de.vantrex.skysens.client.skyblock.dungeon.map;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.GameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The current Catacombs run as the dungeon map shows it: the room layout ({@link DungeonMapLayout}, read from the map in
 * the last hotbar slot a few times a second), whether the blood door is open yet, and the tile the player stands on.
 * Everything is reset when a new instance (world) is entered and on leaving SkyBlock; {@link #getRunId()} changes then,
 * so consumers can reset their own per-run state.
 * <p>
 * Blood open: "The BLOOD DOOR has been opened!", or any line of the Watcher (he only talks once blood is open).
 */
public final class DungeonMapTracker implements AfterTickFeature, GameMessageListeningFeature {

    @Getter
    private static final DungeonMapTracker instance = new DungeonMapTracker();

    private static final Pattern BLOOD_OPENED = Pattern.compile("^(?:The BLOOD DOOR has been opened!|\\[BOSS] The Watcher: .*)$");
    /** The dungeon map is always in the last hotbar slot. */
    private static final int MAP_SLOT = 8;
    private static final int READ_INTERVAL_TICKS = 5;

    private @Nullable ClientLevel level;
    private @Nullable MapId mapId;
    private DungeonMapLayout.@Nullable MapGrid grid;
    private @Nullable DungeonMapLayout layout;
    @Getter
    private boolean bloodOpened;
    @Getter
    private int runId;
    private int ticks;

    private DungeonMapTracker() {
        EventListenerRegistry.REGISTRY.registerListener(event -> this.reset(null), SkyblockQuitEvent.class);
    }

    /** Whether the player is in a Catacombs instance. */
    public static boolean isInCatacombs() {
        return LocationService.getInstance().getCurrentLocation() == SkyblockLocationEnum.CATACOMBS;
    }

    @Override
    public boolean isActive() {
        return isInCatacombs();
    }

    @Override
    public int priority() {
        // before the features that read the layout in the same tick
        return -10;
    }

    @Override
    public void afterTick() {
        final Minecraft minecraft = Minecraft.getInstance();
        final ClientLevel currentLevel = minecraft.level;
        final LocalPlayer player = minecraft.player;
        if (currentLevel == null || player == null) {
            return;
        }
        if (currentLevel != this.level) {
            this.reset(currentLevel);
        }
        if (++this.ticks % READ_INTERVAL_TICKS == 0) {
            this.readMap(player, currentLevel);
        }
    }

    private void readMap(LocalPlayer player, ClientLevel currentLevel) {
        final ItemStack stack = player.getInventory().getItem(MAP_SLOT);
        if (stack.is(Items.FILLED_MAP) && stack.has(DataComponents.MAP_ID)) {
            this.mapId = stack.get(DataComponents.MAP_ID);
        }
        if (this.mapId == null) {
            return;
        }
        final MapItemSavedData data = MapItem.getSavedData(this.mapId, currentLevel);
        if (data == null || !DungeonMapLayout.isDungeonMap(data.colors)) {
            return;
        }
        if (this.grid == null) {
            this.grid = DungeonMapLayout.MapGrid.find(data.colors);
            if (this.grid == null) {
                return;
            }
            this.layout = DungeonMapLayout.parse(data.colors, this.grid);
            // the player starts in the entrance: shows in debug whether map tiles and world tiles line up on this floor
            final int tile = DungeonMapLayout.tileAt(player.getX(), player.getZ());
            ClientUtil.sendDebug("Dungeon map: grid " + this.grid + ", player on tile " + tile + " ("
                    + this.layout.typeAt(tile) + ", expected ENTRANCE)");
            return;
        }
        this.layout = DungeonMapLayout.parse(data.colors, this.grid);
    }

    private void reset(@Nullable ClientLevel newLevel) {
        this.level = newLevel;
        this.mapId = null;
        this.grid = null;
        this.layout = null;
        this.bloodOpened = false;
        this.ticks = 0;
        this.runId++;
    }

    @Override
    public void onGameMessage(Component message, boolean overlay) {
        if (overlay || this.bloodOpened || !SkysensClient.getInstance().isOnSkyBlock() || !isInCatacombs()) {
            return;
        }
        if (BLOOD_OPENED.matcher(ChatUtil.strip(message.getString())).matches()) {
            this.bloodOpened = true;
        }
    }

    /** The room layout of this run as far as the map shows it, null before the map was read. */
    public @Nullable DungeonMapLayout getLayout() {
        return this.layout;
    }

    /** The tile the player stands on, -1 outside the room grid (boss room) or without a player. */
    public int getPlayerTile() {
        final LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? -1 : DungeonMapLayout.tileAt(player.getX(), player.getZ());
    }
}
