package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.BlockBreakFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.event.CropFeverChangeEvent;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.garden.CropBlocks;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.TreeMap;

/**
 * SkySens' own Crop Fever tracker (T038): one {@code garden.cropfever} SPAN per fever, with the bonus crops it gave
 * and the crops broken during it and since the previous fever. Those are client break counts ("clicks", like
 * SkyHanni's CropClickEvent), not Hypixel's collection: cane and cactus fall by server updates after the first break. The bonus crops' value is booked by the drop
 * pipeline under "Crop Fever" (activity group Garden), see {@code DropService}. Read-only. Client thread.
 */
@SkySensFeature
public class CropFeverFeature implements BlockBreakFeature {

    /** The drops of the running fever by rarity word ("UNCOMMON", "RARE", "CRAZY RARE"). */
    private final Map<String, Integer> rarities = new TreeMap<>();
    private final Map<String, Long> blocksDuring = new TreeMap<>();
    private long blocksOutside;
    private boolean active;

    public CropFeverFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this::onChange, CropFeverChangeEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(this::onDrop, ItemDropEvent.class);
    }

    private void onChange(CropFeverChangeEvent event) {
        if (event.isActive()) {
            this.active = true;
            this.rarities.clear();
            this.blocksDuring.clear();
            return;
        }
        if (!this.active) {
            return;
        }
        this.active = false;
        final long during = this.blocksDuring.values().stream().mapToLong(Long::longValue).sum();
        final int drops = this.rarities.values().stream().mapToInt(Integer::intValue).sum();
        final BiEvent bi = BiEvent.span(EventTypes.GARDEN_CROP_FEVER, event.durationMs())
                .key(topCrop()).amount(1).occurredAt(event.getEndedAtMs())
                .attribute(AttributeKeys.DROPS, String.valueOf(drops))
                .attribute(AttributeKeys.DROP_RARITIES, join(this.rarities))
                .attribute(AttributeKeys.BLOCKS_DURING, String.valueOf(during))
                .attribute(AttributeKeys.BLOCKS_OUTSIDE, String.valueOf(this.blocksOutside))
                .attribute(AttributeKeys.ACTIVITY, ProfitService.CROP_FEVER)
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(ProfitService.CROP_FEVER));
        if (!event.isComplete()) {
            bi.attribute(AttributeKeys.COMPLETE, "false");
        }
        BiRecorder.getInstance().record(bi);
        this.blocksOutside = 0;
    }

    private void onDrop(ItemDropEvent event) {
        final ChatDrop chat = event.getChat();
        if (this.active && chat != null && chat.signal() == DropSignal.CROP_FEVER) {
            this.rarities.merge(chat.prefix().replace(" DROP!", ""), 1, Integer::sum);
        }
    }

    @Override
    public void onBlockBreak(@NotNull BlockPos pos, @NotNull BlockState state) {
        if (LocationService.getInstance().getCurrentLocation() != SkyblockLocationEnum.THE_GARDEN) {
            return;
        }
        int age = -1;
        int maxAge = -1;
        for (final var property : state.getProperties()) {
            if (property instanceof IntegerProperty integer && integer.getName().equals("age")) {
                age = state.getValue(integer);
                maxAge = integer.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(-1);
            }
        }
        final String crop = CropBlocks.brokenCrop(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), age, maxAge);
        if (crop != null) {
            this.onCropBroken(crop);
        }
    }

    /** A crop the player broke on the Garden ({@code crop} = {@code MELON}, {@code WHEAT}, ...). */
    void onCropBroken(String crop) {
        if (this.active) {
            this.blocksDuring.merge(crop, 1L, Long::sum);
        } else {
            this.blocksOutside++;
        }
    }

    /** The crop broken most during the fever, {@code UNKNOWN} if none (no block hook data). */
    private String topCrop() {
        return this.blocksDuring.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("UNKNOWN");
    }

    private static String join(Map<String, Integer> counts) {
        final StringBuilder sb = new StringBuilder();
        counts.forEach((k, v) -> sb.append(sb.isEmpty() ? "" : ",").append(k.replace(' ', '_')).append(':').append(v));
        return sb.isEmpty() ? null : sb.toString();
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
