package de.vantrex.skysens.client.core.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * The player broke a block on this client: {@code MultiPlayerGameMode.destroyBlock}, called once per block the client
 * removes (instant-break crops included). Blocks removed by server block updates (cane above a broken one, abilities
 * that break far away) are not reported. Called with the state from before the break, only while on SkyBlock.
 * Read-only: nothing is sent or cancelled.
 */
public interface BlockBreakFeature extends Feature {

    void onBlockBreak(@NotNull BlockPos pos, @NotNull BlockState state);

}
