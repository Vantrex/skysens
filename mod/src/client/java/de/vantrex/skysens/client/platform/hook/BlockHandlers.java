package de.vantrex.skysens.client.platform.hook;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.feature.FeatureService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Dispatches the player's block breaks (from {@code MultiPlayerGameModeMixin}) to the {@code BlockBreakFeature}s. */
public final class BlockHandlers {

    private BlockHandlers() {
    }

    public static void onBlockBreak(BlockPos pos) {
        if (!SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        final BlockState state = level.getBlockState(pos);
        for (final var feature : FeatureService.getInstance().getFeatureRegistry().getBlockBreakFeature()) {
            if (feature.isActive()) {
                feature.onBlockBreak(pos, state);
            }
        }
    }

}
