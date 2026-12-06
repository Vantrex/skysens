package de.vantrex.skysens.backend.prices.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PriceFeedHeaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * {@code GET /api/v1/prices/market} and {@code GET /api/v1/prices/catalog}: the price feeds for the networth engine.
 * Login required (the bearer filter covers every {@code /api/v1} path outside {@code /public}): SkyHelper's list has no
 * licence, so it is served only to logged-in players, never as a public mirror.
 *
 * <p>The body is stored gzipped and sent as is ({@code Content-Encoding: gzip}) to clients that accept gzip, plain
 * otherwise. A matching {@code If-None-Match} gets 304 without a body. 503 until the first good download.
 */
@RestController
public class PriceFeedController {

    private final PriceFeedQuery feeds;

    PriceFeedController(PriceFeedQuery feeds) {
        this.feeds = feeds;
    }

    @GetMapping(ApiPaths.PRICES_MARKET)
    public ResponseEntity<byte[]> market(AuthenticatedPlayer player, WebRequest request,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding) {
        return serve(PriceFeedName.MARKET, request, acceptEncoding);
    }

    @GetMapping(ApiPaths.PRICES_CATALOG)
    public ResponseEntity<byte[]> catalog(AuthenticatedPlayer player, WebRequest request,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding) {
        return serve(PriceFeedName.CATALOG, request, acceptEncoding);
    }

    private ResponseEntity<byte[]> serve(PriceFeedName name, WebRequest request, String acceptEncoding) {
        PriceFeed feed = feeds.current(name).orElseThrow(() -> new ApiException(
                ApiException.Status.SERVICE_UNAVAILABLE, ApiErrorCodes.UNAVAILABLE,
                "The " + name.key() + " price feed is not loaded yet", 60));
        // Sets 304 and the ETag header itself; nothing else is written then.
        if (request.checkNotModified(feed.etag())) {
            return null;
        }
        boolean gzip = acceptsGzip(acceptEncoding);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .eTag(feed.etag())
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING)
                .header(PriceFeedHeaders.FETCHED_AT, Long.toString(feed.fetchedAt().toEpochMilli()))
                .contentType(MediaType.APPLICATION_JSON);
        if (gzip) {
            return response.header(HttpHeaders.CONTENT_ENCODING, "gzip").body(feed.gzip());
        }
        return response.body(gunzip(feed.gzip()));
    }

    /** Whether {@code Accept-Encoding} lists gzip (or {@code *}) without {@code q=0}. */
    static boolean acceptsGzip(String acceptEncoding) {
        if (acceptEncoding == null) {
            return false;
        }
        for (String part : acceptEncoding.split(",")) {
            String[] fields = part.split(";");
            String coding = fields[0].strip();
            if (!coding.equalsIgnoreCase("gzip") && !coding.equals("*")) {
                continue;
            }
            boolean refused = false;
            for (int i = 1; i < fields.length; i++) {
                String parameter = fields[i].strip().toLowerCase(Locale.ROOT).replace(" ", "");
                if (parameter.matches("q=0(\\.0{0,3})?")) {
                    refused = true;
                }
            }
            if (!refused) {
                return true;
            }
        }
        return false;
    }

    private static byte[] gunzip(byte[] gzip) {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gzip))) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
