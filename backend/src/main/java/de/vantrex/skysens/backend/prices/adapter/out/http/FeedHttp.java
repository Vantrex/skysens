package de.vantrex.skysens.backend.prices.adapter.out.http;

import de.vantrex.skysens.backend.prices.application.service.PriceFeedProperties;
import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** What both downloads share: the HTTP client, gzip, the body size limit and the error mapping. */
final class FeedHttp {

    private FeedHttp() {
    }

    static RestClient restClient(PriceFeedProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    /**
     * GETs {@code url} (asking for gzip) and reads a 200 answer's body with {@code read}, at most {@code maxBytes}
     * after decompression.
     *
     * @throws PriceSourceException on any other status, a connection error, a timeout or a too large body; whatever
     *                              {@code read} throws is passed on
     */
    static <T> T get(RestClient client, String url, String source, long maxBytes, Function<InputStream, T> read) {
        try {
            return client.get().uri(URI.create(url)).header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status != 200) {
                            throw new PriceSourceException(source + " answered HTTP " + status);
                        }
                        boolean gzip = "gzip".equalsIgnoreCase(
                                String.valueOf(response.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING)).strip());
                        try (InputStream raw = response.getBody();
                                InputStream body = new LimitedInputStream(
                                        gzip ? new GZIPInputStream(raw) : raw, maxBytes, source)) {
                            return read.apply(body);
                        }
                    });
        } catch (RestClientException e) {
            Throwable cause = e.getCause() instanceof IOException io ? io : e;
            throw new PriceSourceException(source + " failed: " + cause.getClass().getSimpleName(), e);
        }
    }

    /** Fails a read once more than {@code max} bytes came through. */
    static final class LimitedInputStream extends FilterInputStream {

        private final long max;
        private final String source;
        private long count;

        LimitedInputStream(InputStream in, long max, String source) {
            super(in);
            this.max = max;
            this.source = source;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) {
                counted(1);
            }
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int n = super.read(buffer, offset, length);
            if (n > 0) {
                counted(n);
            }
            return n;
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = super.skip(n);
            counted(skipped);
            return skipped;
        }

        private void counted(long n) {
            count += n;
            if (count > max) {
                throw new PriceSourceException(source + " answer is larger than " + max + " bytes");
            }
        }
    }
}
