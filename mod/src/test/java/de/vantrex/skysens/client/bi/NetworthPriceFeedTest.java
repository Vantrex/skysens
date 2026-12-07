package de.vantrex.skysens.client.bi;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The pure parts of {@link NetworthPriceFeed}: the lowest BIN id mapping and the market feed parser. */
class NetworthPriceFeedTest {

    @Test
    void mapsSkyHelperIdsToLowestBinIds() {
        assertEquals("ENDER_DRAGON;4", NetworthPriceFeed.neuId("LVL_100_LEGENDARY_ENDER_DRAGON"));
        assertEquals("GOLDEN_DRAGON;4", NetworthPriceFeed.neuId("LVL_200_LEGENDARY_GOLDEN_DRAGON"));
        assertEquals("MUSIC_RUNE;3", NetworthPriceFeed.neuId("RUNE_MUSIC_3"));
        assertEquals("ULTIMATE_SOUL_EATER;5", NetworthPriceFeed.neuId("ENCHANTMENT_ULTIMATE_SOUL_EATER_5"));
        assertEquals("HYPERION", NetworthPriceFeed.neuId("HYPERION"));
    }

    @Test
    void parsesTheMarketFeed() throws IOException {
        final Map<String, Double> prices = NetworthPriceFeed.parseMarket(new ByteArrayInputStream(
                "{\"HYPERION\":512000000,\"COAL\":2.5,\"ZERO\":0,\"ODD\":\"x\"}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(Map.of("HYPERION", 512_000_000.0, "COAL", 2.5), prices);
        assertThrows(IOException.class, () -> NetworthPriceFeed.parseMarket(
                new ByteArrayInputStream("[1,2]".getBytes(StandardCharsets.UTF_8))));
    }
}
