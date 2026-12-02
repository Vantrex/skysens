package de.vantrex.skysens.client.features.coins;

import de.vantrex.skysens.client.features.trading.TradeLineParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** T008's real chat parser feeding the attributor, the way CoinsTracker's BiRecorder observer does. */
class CoinsTradeChainTest {

    private static List<CoinsAttributor.Change> hint(CoinsAttributor a, String line, long now) {
        final TradeLineParser.Trade trade = TradeLineParser.parse(line, "Vantrex").orElseThrow();
        // CoinsTracker.onBiEvent: reason from the type prefix, 1 coin tolerance
        final String reason = trade.type().startsWith("bazaar.") ? "BAZAAR" : "AH";
        return a.addHint(reason, trade.coins(), 1, now);
    }

    @Test
    void bazaarInstantBuy() {
        final CoinsAttributor a = new CoinsAttributor();
        a.onReading(10_000_000, 0);
        a.onReading(9_094_343, 1_000);
        final var out = hint(a, "[Bazaar] Bought 3x Heavy Pearl for 905,657 coins!", 1_200);
        assertEquals(List.of(new CoinsAttributor.Change("BAZAAR", -905_657)), out);
    }

    @Test
    void ahCollectedBeforeThePurseMoves() {
        final CoinsAttributor a = new CoinsAttributor();
        a.onReading(1_000_000, 0);
        hint(a, "You collected 69,000 coins from selling Travel Scroll to Howling Cave to [MVP+] Someone in an auction!", 500);
        final var out = a.onReading(1_069_000, 800);
        assertEquals(List.of(new CoinsAttributor.Change("AH", 69_000)), out);
    }
}
