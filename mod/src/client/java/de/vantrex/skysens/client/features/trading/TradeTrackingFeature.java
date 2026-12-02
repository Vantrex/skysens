package de.vantrex.skysens.client.features.trading;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.player.PlayerService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * Records the player's own Bazaar and Auction House trades as BI events, from the chat lines the server sent
 * (read-only, see docs/architecture/bi.md). Independent of the bazaar order alerts and of {@code BazaarOrderService}:
 * the order overlay keeps working with BI off or the backend down. Raw messages mean other mods' lines and
 * chat stacking never reach the parser.
 */
@SkySensFeature
public class TradeTrackingFeature implements RawGameMessageListeningFeature {

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !this.isActive() || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        TradeLineParser.parse(text, PlayerService.getInstance().getCurrentPlayerName()).ifPresent(trade -> {
            final BiEvent event = trade.mark() ? BiEvent.mark(trade.type()) : BiEvent.delta(trade.type());
            event.key(trade.key());
            if (trade.amount() != null) {
                event.amount(trade.amount());
            }
            if (trade.coins() != null) {
                event.coins(trade.coins());
            }
            trade.attributes().forEach(event::attribute);
            BiRecorder.getInstance().record(event);
        });
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
