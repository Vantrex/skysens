package de.vantrex.skysens.backend.prices.adapter.out.json;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JacksonPriceFeedEncoderTest {

    private final JacksonPriceFeedEncoder encoder = new JacksonPriceFeedEncoder();

    @Test
    void marketIsSortedCompactAndKeepsWholeNumbersWhole() {
        Map<String, Double> prices = new LinkedHashMap<>();
        prices.put("ZOMBIE", 12.0);
        prices.put("ABICASE", 7_600_000.0);
        prices.put("CHEAP", 0.1);

        String json = new String(encoder.market(prices), StandardCharsets.UTF_8);

        assertThat(json).isEqualTo("{\"ABICASE\":7600000,\"CHEAP\":0.1,\"ZOMBIE\":12}");
    }

    @Test
    void equalContentGivesEqualBytesWhateverTheOrder() {
        Map<String, Double> a = new LinkedHashMap<>();
        a.put("A", 1.0);
        a.put("B", 2.0);
        Map<String, Double> b = new LinkedHashMap<>();
        b.put("B", 2.0);
        b.put("A", 1.0);

        assertThat(encoder.market(a)).isEqualTo(encoder.market(b));
    }

    @Test
    void catalogLeavesOutNullsAndKeepsTheCosts() {
        NetworthCatalogItem item = new NetworthCatalogItem("BOOTS", 2000.0, true, "COOP", "Arachne's Boots", "RARE",
                List.of(new NetworthGemstoneSlot("COMBAT", null)),
                List.of(List.of(new NetworthItemCost("ESSENCE", "SPIDER", null, 15, null))), null);

        String json = new String(encoder.catalog(new NetworthCatalogResponse(42L, Map.of("ARACHNE_BOOTS", item))),
                StandardCharsets.UTF_8);

        assertThat(json).isEqualTo("{\"fetchedAt\":42,\"items\":{\"ARACHNE_BOOTS\":{\"category\":\"BOOTS\","
                + "\"npcSellPrice\":2000.0,\"soulbound\":true,\"soulboundType\":\"COOP\","
                + "\"name\":\"Arachne's Boots\",\"tier\":\"RARE\",\"gemstoneSlots\":[{\"slotType\":\"COMBAT\"}],"
                + "\"upgradeCosts\":[[{\"type\":\"ESSENCE\",\"essenceType\":\"SPIDER\",\"amount\":15}]]}}}");
    }
}
