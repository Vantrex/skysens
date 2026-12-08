package de.vantrex.skysens.backend.networth.adapter.out.prices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

/** The stored feeds as the prices feature writes them (gzipped JSON). */
class JacksonPriceFeedReaderTest {

    private final JacksonPriceFeedReader reader = new JacksonPriceFeedReader();

    private static PriceFeed feed(PriceFeedName name, String json) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return new PriceFeed(name, Instant.EPOCH, "e", bytes.toByteArray());
    }

    @Test
    void readsMarketAndCatalog() throws IOException {
        assertThat(reader.market(feed(PriceFeedName.MARKET, "{\"HYPERION\":1200000000,\"WHEAT\":2.5}")))
                .containsEntry("HYPERION", 1.2e9).containsEntry("WHEAT", 2.5);
        assertThat(reader.catalog(feed(PriceFeedName.CATALOG,
                "{\"fetchedAt\":1,\"items\":{\"TERROR_HELMET\":{\"category\":\"HELMET\",\"name\":\"Terror Helmet\"}}}")))
                .containsKey("TERROR_HELMET");
        assertThatThrownBy(() -> reader.market(feed(PriceFeedName.MARKET, "not json")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
