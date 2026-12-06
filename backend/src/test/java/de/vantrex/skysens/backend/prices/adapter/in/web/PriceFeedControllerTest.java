package de.vantrex.skysens.backend.prices.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.common.error.ApiException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;

/** What the API test can't reach easily: 503 before the first download, and the {@code Accept-Encoding} parsing. */
class PriceFeedControllerTest {

    @Test
    void unavailableUntilTheFirstGoodDownload() {
        PriceFeedController controller = new PriceFeedController(name -> Optional.empty());
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThatThrownBy(() -> controller.market(null, request, "gzip"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(ApiException.Status.SERVICE_UNAVAILABLE);
                    assertThat(e.retryAfterSeconds()).isPositive();
                });
    }

    @Test
    void acceptsGzipOnlyWhenListedWithoutQZero() {
        assertThat(PriceFeedController.acceptsGzip("gzip")).isTrue();
        assertThat(PriceFeedController.acceptsGzip("deflate, GZIP;q=0.5")).isTrue();
        assertThat(PriceFeedController.acceptsGzip("*")).isTrue();
        assertThat(PriceFeedController.acceptsGzip(null)).isFalse();
        assertThat(PriceFeedController.acceptsGzip("identity")).isFalse();
        assertThat(PriceFeedController.acceptsGzip("gzip;q=0")).isFalse();
        assertThat(PriceFeedController.acceptsGzip("gzip; q=0.000")).isFalse();
        assertThat(PriceFeedController.acceptsGzip("br, x-gzip")).isFalse();
    }
}
