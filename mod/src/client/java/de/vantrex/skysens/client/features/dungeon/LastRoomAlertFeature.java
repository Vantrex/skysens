package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.dungeon.config.LastRoomAlertAccordion;
import de.vantrex.skysens.client.skyblock.dungeon.map.DungeonMapLayout;
import de.vantrex.skysens.client.skyblock.dungeon.map.DungeonMapTracker;
import de.vantrex.skysens.client.util.ClientUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shows "Last Room!" as a title when the player is in the room that connects to the blood room through the blood door,
 * while the blood door isn't open yet: the next door to open is blood. Once per room and run, never after blood opened,
 * nothing outside the Catacombs or off the room grid (boss room). Checked every tick rather than on entering, because
 * the map draws a room's doors only once the room is discovered, a moment after walking in.
 */
@SkySensFeature
public class LastRoomAlertFeature implements AfterTickFeature {

    /** Tiles of rooms already announced this run. */
    private final Set<Integer> announcedTiles = new HashSet<>();
    private int runId = -1;

    private static LastRoomAlertAccordion config() {
        return SkysensConfig.getInstance().dungeonCategory.lastRoomAlert;
    }

    @Override
    public boolean isActive() {
        return config().enabled && DungeonMapTracker.isInCatacombs();
    }

    @Override
    public void afterTick() {
        final DungeonMapTracker tracker = DungeonMapTracker.getInstance();
        if (tracker.getRunId() != this.runId) {
            this.runId = tracker.getRunId();
            this.announcedTiles.clear();
        }
        final DungeonMapLayout layout = tracker.getLayout();
        if (layout == null || tracker.isBloodOpened()) {
            return;
        }
        final int room = layout.roomAt(tracker.getPlayerTile());
        if (room < 0 || !layout.roomsNextToBlood().contains(room)) {
            return;
        }
        final List<Integer> tiles = layout.tilesOf(room);
        if (tiles.stream().anyMatch(this.announcedTiles::contains)) {
            return;
        }
        this.announcedTiles.addAll(tiles);
        ClientUtil.sendTitle(Component.literal("Last Room!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
                Component.literal("The blood door is next").withStyle(ChatFormatting.GRAY), 5, 40, 10);
        if (config().playSound) {
            ClientUtil.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0F, 1.0F);
        }
    }
}
