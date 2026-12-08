package de.vantrex.skysens.backend.patchradar.adapter.out.forum;

import de.vantrex.skysens.backend.patchradar.application.port.out.ForumSource;
import de.vantrex.skysens.backend.patchradar.application.service.PatchRadarProperties;
import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchRadarRules;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The hypixel.net forum over HTTP: the feeds with {@code If-Modified-Since} (the forum sends {@code Last-Modified}
 * and answers 304, but no {@code ETag}), the thread pages plain. Every request carries the configured
 * {@code User-Agent}; redirects are not followed, answers are limited in size.
 */
@Component
class ForumHttpClient implements ForumSource {

    private final RestClient restClient;
    private final PatchRadarProperties properties;

    @Autowired
    ForumHttpClient(PatchRadarProperties properties) {
        this(restClient(properties), properties);
    }

    ForumHttpClient(RestClient restClient, PatchRadarProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    private static RestClient restClient(PatchRadarProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public FeedResult feed(PatchSource source, String ifModifiedSince) {
        String url = switch (source) {
            case ALPHA -> properties.alphaFeedUrl();
            case LIVE -> properties.liveFeedUrl();
        };
        String what = source + " feed";
        try {
            return restClient.get().uri(URI.create(url))
                    .header(HttpHeaders.USER_AGENT, properties.userAgent())
                    .header(HttpHeaders.ACCEPT, "application/rss+xml, application/xml;q=0.9, */*;q=0.1")
                    .header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                    .headers(headers -> {
                        if (ifModifiedSince != null) {
                            headers.set(HttpHeaders.IF_MODIFIED_SINCE, ifModifiedSince);
                        }
                    })
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        String lastModified = response.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED);
                        if (status == 304) {
                            return FeedResult.unchanged(lastModified == null ? ifModifiedSince : lastModified);
                        }
                        if (status != 200) {
                            throw new ForumException(what + " answered HTTP " + status);
                        }
                        byte[] body = read(response.getBody(), gzip(response.getHeaders()), what);
                        return new FeedResult(false, lastModified,
                                ForumRss.parse(new ByteArrayInputStream(body), source));
                    });
        } catch (RestClientException e) {
            throw new ForumException(what + " failed: " + rootName(e), e);
        }
    }

    @Override
    public List<NoteLine> threadLines(String url) {
        if (!PatchRadarRules.threadUrl(url)) {
            throw new ForumException("not a hypixel.net thread link");
        }
        String what = "thread page";
        try {
            String html = restClient.get().uri(URI.create(url))
                    .header(HttpHeaders.USER_AGENT, properties.userAgent())
                    .header(HttpHeaders.ACCEPT, "text/html")
                    .header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status != 200) {
                            throw new ForumException(what + " answered HTTP " + status);
                        }
                        return new String(read(response.getBody(), gzip(response.getHeaders()), what),
                                StandardCharsets.UTF_8);
                    });
            return PostHtml.threadLines(html);
        } catch (RestClientException e) {
            throw new ForumException(what + " failed: " + rootName(e), e);
        }
    }

    @Override
    public List<NoteLine> contentLines(String html) {
        return PostHtml.contentLines(html);
    }

    private static boolean gzip(HttpHeaders headers) {
        return "gzip".equalsIgnoreCase(String.valueOf(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).strip());
    }

    private byte[] read(InputStream raw, boolean gzip, String what) throws IOException {
        long max = properties.maxBodyBytes();
        try (InputStream body = gzip ? new GZIPInputStream(raw) : raw) {
            byte[] bytes = body.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, max + 1));
            if (bytes.length > max) {
                throw new ForumException(what + " answer is larger than " + max + " bytes");
            }
            return bytes;
        }
    }

    private static String rootName(RestClientException e) {
        Throwable cause = e.getCause() instanceof IOException io ? io : e;
        return cause.getClass().getSimpleName();
    }
}
